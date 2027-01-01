package com.jagapathi.slidekick.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

/**
 * Bridges touch taps onto `androidx.tv.material3` interactive controls (`Button`,
 * `OutlinedButton`, `IconButton`, `Tab`, clickable `Surface`), which only handle D-pad key events
 * and accessibility semantics internally. Uses a [ModifierNodeElement] so recompositions with fresh
 * lambdas never restart the pointer-input coroutine.
 */
internal fun Modifier.onTouchClick(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = this then TouchClickElement(enabled = enabled, onClick = onClick)

private class TouchClickElement(
    private val enabled: Boolean,
    private val onClick: () -> Unit
) : ModifierNodeElement<TouchClickNode>() {
    override fun create(): TouchClickNode = TouchClickNode(enabled = enabled, onClick = onClick)

    override fun update(node: TouchClickNode) {
        node.enabled = enabled
        node.onClick = onClick
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "onTouchClick"
        properties["enabled"] = enabled
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TouchClickElement) return false
        return enabled == other.enabled && onClick == other.onClick
    }

    override fun hashCode(): Int = 31 * enabled.hashCode() + onClick.hashCode()
}

private class TouchClickNode(
    var enabled: Boolean,
    var onClick: () -> Unit
) : DelegatingNode() {
    init {
        delegate(
            SuspendingPointerInputModifierNode {
                detectTapGestures(
                    onTap = {
                        if (enabled) onClick()
                    }
                )
            }
        )
    }
}
