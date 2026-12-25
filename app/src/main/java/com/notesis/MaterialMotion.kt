package com.notesis

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** One response family: contact, selection, then a larger surface arriving. */
internal object MaterialMotion {
    const val START_SCALE = 0.92f
    const val PRESS = 0.10f
    const val EFFECTS = 0.16f
    const val SELECTION = 0.24f
    const val CONTAINER = 0.30f
    const val EXIT = 0.22f

    /** Raw for PopupGrowth/dialogs, which apply the global speed exactly once. */
    fun <T> rawContainer(): SpringSpec<T> = spring(1f, springStiffness(CONTAINER))
    fun <T> rawExit(): SpringSpec<T> = spring(1f, springStiffness(EXIT))
    fun <T> selection(): SpringSpec<T> = motionSpring(SELECTION, 1f)
    fun <T> effects(): SpringSpec<T> = motionSpring(EFFECTS, 1f)
    /** Out of a press: past its size by a hair and back, as something soft let go. */
    fun <T> springBack(): SpringSpec<T> = motionSpring(0.30f, 0.55f)
    /** Up under a hovering pen and down as it leaves, without a wobble: it happens in passing. */
    fun <T> hover(): SpringSpec<T> = motionSpring(0.26f, 0.9f)
    /** A tab's pill sliding to the next, its row giving way: lands with the least give. */
    fun <T> tab(): SpringSpec<T> = motionSpring(0.32f, 0.82f)
    /** Into a press, at once. */
    fun <T> press(): SpringSpec<T> = motionSpring(PRESS, 1f)
}

/** The press and hover every control shares; see [contactMotion]. */
@Composable
internal fun Modifier.materialPressFeedback(source: InteractionSource, enabled: Boolean = true, gives: Boolean = true): Modifier =
    contactMotion(source, enabled, gives = gives)

/** A sidebar or panel coming in from the edge: the container spring. */
internal fun <T> sidebarOpen(): SpringSpec<T> = motionSpring(MaterialMotion.CONTAINER, 1f)

/** And going back out past it: the exit spring. */
internal fun <T> sidebarClose(): SpringSpec<T> = motionSpring(MaterialMotion.EXIT, 1f)

/** A short forward/backward transition, derived from navigation history rather than page order. */
internal fun materialPageDirection(oldDepth: Int, newDepth: Int): Int = if (newDepth >= oldDepth) 1 else -1
