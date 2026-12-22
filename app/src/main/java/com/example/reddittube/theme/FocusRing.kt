package com.lean.reddittube.theme

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.Dp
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
private class FocusRingNode(private val interactionSource: InteractionSource, private val circle: Boolean = false) : Modifier.Node(), DrawModifierNode {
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
                cornerRadius = CornerRadius(if (circle) (size.minDimension - stroke) / 2 else 12.dp.toPx()),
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

/** [RippleWithFocusRing] for round buttons, whose circle clip would cut the corners off the square ring. */
object CircleRippleWithFocusRing : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : DelegatingNode() {
        init {
            delegate(ripple().create(interactionSource))
            delegate(FocusRingNode(interactionSource, circle = true))
        }
    }
    override fun hashCode(): Int = -4
    override fun equals(other: Any?) = other === this
}

/** The white focus ring disappears on a white (selected) tab, so a selected tab gets a dark ring instead. */
fun Modifier.darkRingWhenFocused(enabled: Boolean, radius: Dp): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    onFocusChanged { focused = it.isFocused }
        .then(if (focused && enabled) Modifier.border(3.dp, Color(0xFF6B6B6B), RoundedCornerShape(radius)) else Modifier)
}
