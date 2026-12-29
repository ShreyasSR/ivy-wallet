package com.ivy.main

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/** What holding a button does: [onStart] once it's held long enough, [onEnd] on release. */
class HoldAction(val onStart: () -> Unit, val onEnd: () -> Unit)

/**
 * Detects a press and hold, leaving taps and drags to the other handlers of the button.
 * Once it's a hold, the rest of the gesture is consumed so that nothing else reacts to it.
 */
fun Modifier.onHold(action: () -> HoldAction?): Modifier =
    // never restarted, else a recomposition during a hold would lose the release
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val hold = action() ?: return@awaitEachGesture

            // null when the finger stayed down and in place for the whole timeout
            val interrupted = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                do {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    val moved = change != null &&
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                } while (change != null && change.pressed && !moved)
            }
            if (interrupted != null) return@awaitEachGesture

            hold.onStart()
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            } finally {
                hold.onEnd()
            }
        }
    }
