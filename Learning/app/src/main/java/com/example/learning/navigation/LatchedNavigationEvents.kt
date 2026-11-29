package com.example.learning.navigation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * A screen's one-shot navigation intents, latched so a single gesture navigates once. A fast
 * double-tap, or a tap landing during the slide transition while the leaving screen is still
 * interactive, would otherwise queue two intents and push the destination twice (forcing a double
 * back-press). Once an intent is sent the latch drops any further one until the screen is shown
 * again ([onScreenResumed], forwarded from the composable's ON_RESUME).
 */
class LatchedNavigationEvents<E> {
    private val channel = Channel<E>(Channel.BUFFERED)
    val events: Flow<E> = channel.receiveAsFlow()

    private var navigating = false

    fun onScreenResumed() { navigating = false }

    fun navigate(event: E) {
        if (claimLatch()) channel.trySend(event)
    }

    /**
     * Navigate once [action] has run, e.g. focusing the chosen stop before popping back to Home. The
     * latch is claimed before launching, so the second tap of a double-tap is dropped even though
     * the first hasn't navigated yet.
     */
    fun navigateAfter(scope: CoroutineScope, action: suspend () -> E) {
        if (claimLatch()) scope.launch { channel.trySend(action()) }
    }

    private fun claimLatch(): Boolean {
        if (navigating) return false
        navigating = true
        return true
    }
}
