package com.lumi.mmd.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DrawModifierNode
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch

/** A short press and spring return, without changing hit targets or layout. */
internal data object PressFeedback : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): Modifier.Node = PressNode(interactionSource)
}

private class PressNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private val amount = Animatable(0f)
    private var touch = Offset.Zero

    override fun onAttach() {
        coroutineScope.launch {
            amount.snapTo(0f)
            source.interactions.filterIsInstance<PressInteraction>().collectLatest {
                if (it is PressInteraction.Press) { touch = it.pressPosition; amount.animateTo(1f, tween(75)) }
                else amount.animateTo(0f, spring(dampingRatio = .73f, stiffness = 650f))
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val value = amount.value.coerceIn(0f, 1f)
        if (value == 0f) return drawContent()
        scale(if (size.width > 100.dp.toPx()) 1f - value*.012f else 1f - value*.06f) {
            this@draw.drawContent()
        }
        drawRoundRect(Brush.radialGradient(listOf(Color.White.copy(.22f * value), Color(0x498BCBFF).copy(.07f * value)), touch, size.maxDimension.coerceAtLeast(1f)), cornerRadius = CornerRadius(16.dp.toPx()))
    }
}
