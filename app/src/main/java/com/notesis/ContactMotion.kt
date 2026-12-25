package com.notesis

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * How a control answers the pen or a finger, the same everywhere: held over
 * it, the pen makes it stand up a little; pressed, it gives under the tip and
 * springs back when let go. Its edges move by a set distance rather than a
 * share of its size, so a button is seen to grow and a wide card is not
 * thrown about.
 */
internal object ContactMotion {
    /** How far the longest side grows under a hovering pen, in dp, and the most it may be of the whole. */
    const val HOVER_DP = 5f
    const val HOVER_MOST = 0.06f
    /** The same for how far it gives under a press. */
    const val PRESS_DP = 7f
    const val PRESS_MOST = 0.05f
    /** What a picture inside a wide row takes instead: the row hardly moves, so its icon answers for it. */
    const val ICON = 2.5f
}

/**
 * The scale of something [longestPx] long at [contact]: 0 at rest, 1 under a
 * hovering pen, -1 pressed, and wherever a spring is between or past them.
 */
internal fun contactScale(contact: Float, longestPx: Float, density: Float, reach: Float = 1f): Float {
    if (contact == 0f || !(longestPx > 0f) || !contact.isFinite()) return 1f
    val (dp, most) = if (contact > 0f) ContactMotion.HOVER_DP to ContactMotion.HOVER_MOST
        else ContactMotion.PRESS_DP to ContactMotion.PRESS_MOST
    return 1f + contact * reach * min(most, dp * density / longestPx)
}

/** What a control is under: a press counts before a hover, as the pen is still over what it presses. */
internal fun contactTarget(pressed: Boolean, hovered: Boolean, gives: Boolean = true): Float = when {
    pressed && gives -> -1f
    hovered || pressed -> 1f
    else -> 0f
}

/**
 * Hover and press, drawn only: the layout, the hit area and the moment the
 * click lands stay as they were. [source] is the control's own. [reach]
 * stretches it (see [ContactMotion.ICON]); [gives] off, a press lifts as a
 * hover does. Nothing is animated, and no animation is even made, until
 * something touches it, so a list pays for a card only when it is used.
 */
@Composable
internal fun Modifier.contactMotion(
    source: InteractionSource,
    enabled: Boolean = true,
    reach: Float = 1f,
    gives: Boolean = true,
): Modifier {
    val moves = enabled && rememberMotionAllowed() && !LocalSkinSettings.current.highContrast
    return if (moves) this then ContactElement(source, reach, gives) else this
}

private data class ContactElement(
    val source: InteractionSource, val reach: Float, val gives: Boolean,
) : ModifierNodeElement<ContactNode>() {
    override fun create() = ContactNode(source, reach, gives)
    override fun update(node: ContactNode) = node.update(source, reach, gives)
}

private class ContactNode(
    private var source: InteractionSource, private var reach: Float, private var gives: Boolean,
) : Modifier.Node(), DrawModifierNode {
    private val contact = Animatable(0f)
    private var watching: Job? = null
    private var presses = 0
    private var hovers = 0

    override fun onAttach() = watch()

    fun update(source: InteractionSource, reach: Float, gives: Boolean) {
        this.reach = reach
        this.gives = gives
        if (source !== this.source) {
            this.source = source
            if (isAttached) watch()
        }
    }

    private fun watch() {
        watching?.cancel()
        presses = 0
        hovers = 0
        watching = coroutineScope.launch {
            contact.snapTo(0f)
            source.interactions.collect { event ->
                when (event) {
                    is PressInteraction.Press -> presses++
                    is PressInteraction.Release, is PressInteraction.Cancel -> presses = (presses - 1).coerceAtLeast(0)
                    is HoverInteraction.Enter -> hovers++
                    is HoverInteraction.Exit -> hovers = (hovers - 1).coerceAtLeast(0)
                    else -> return@collect
                }
                val target = contactTarget(presses > 0, hovers > 0, gives)
                val released = event is PressInteraction.Release || event is PressInteraction.Cancel
                coroutineScope.launch {
                    contact.animateTo(target, when {
                        presses > 0 -> MaterialMotion.press()
                        released -> MaterialMotion.springBack()
                        else -> MaterialMotion.hover()
                    })
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val s = contactScale(contact.value, maxOf(size.width, size.height), density, reach)
        if (s == 1f) drawContent() else scale(s) { this@draw.drawContent() }
    }
}
