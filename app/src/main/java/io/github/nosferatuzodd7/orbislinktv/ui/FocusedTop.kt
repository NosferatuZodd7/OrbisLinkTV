// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.Focusability
import androidx.compose.ui.focus.FocusTargetModifierNode
import androidx.compose.ui.focus.getFocusedRect
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

/** Where the focused control inside a [focusGroupReading] group is, asked on demand. */
internal class FocusedTop {
    internal var node: FocusTargetModifierNode? = null

    /** The top edge of the focused control inside the group, or null when nothing inside it has the focus. */
    fun read(): Float? = node?.takeIf { it.focusState.hasFocus }?.getFocusedRect()?.top
}

/** A focus group, like Modifier.focusGroup(), that [reader] can ask where its focused control is. */
internal fun Modifier.focusGroupReading(reader: FocusedTop): Modifier = this then FocusedTopElement(reader)

private class FocusedTopElement(val reader: FocusedTop) : ModifierNodeElement<FocusedTopNode>() {
    override fun create() = FocusedTopNode(reader)
    override fun update(node: FocusedTopNode) {
        node.reader.node = null
        node.reader = reader
        reader.node = node.target
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "focusGroupReading"
    }
    override fun equals(other: Any?) = other is FocusedTopElement && other.reader === reader
    override fun hashCode() = reader.hashCode()
}

private class FocusedTopNode(var reader: FocusedTop) : DelegatingNode() {
    val target = delegate(FocusTargetModifierNode(Focusability.Never))

    override fun onAttach() {
        reader.node = target
    }

    override fun onDetach() {
        if (reader.node === target) reader.node = null
    }
}
