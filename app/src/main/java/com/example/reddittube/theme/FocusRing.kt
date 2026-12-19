package com.lean.reddittube.theme

import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.material3.ripple
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// White ring around the focused element, so a D-pad user always sees where the focus is
private class FocusRingNode(private val interactionSource: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private var focused = false

    override fun onAttach() {
        coroutineScope.launch {
            val active = mutableListOf<FocusInteraction.Focus>()
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is FocusInteraction.Focus -> active.add(interaction)
                    is FocusInteraction.Unfocus -> active.remove(interaction.focus)
                }
                val now = active.isNotEmpty()
                if (now != focused) {
                    focused = now
                    invalidateDraw()
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (focused) {
            val stroke = 3.dp.toPx()
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = CornerRadius(12.dp.toPx()),
                style = Stroke(stroke)
            )
        }
    }
}

/** Focus ring only, for elements that deliberately have no touch ripple. */
object FocusRingOnly : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = FocusRingNode(interactionSource)
    override fun hashCode(): Int = -2
    override fun equals(other: Any?) = other === this
}

/** App-wide indication: the usual touch ripple plus the focus ring. */
object RippleWithFocusRing : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : DelegatingNode() {
        init {
            delegate(ripple().create(interactionSource))
            delegate(FocusRingNode(interactionSource))
        }
    }
    override fun hashCode(): Int = -3
    override fun equals(other: Any?) = other === this
}
