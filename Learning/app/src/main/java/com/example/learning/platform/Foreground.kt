package com.example.learning.platform

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the app is in the foreground (one of its screens is showing). Location and realtime only
 * run while it is.
 */
interface AppForegroundSource {
    val inForeground: StateFlow<Boolean>
}

class FakeAppForegroundSource(inForeground: Boolean = true) : AppForegroundSource {
    private val _inForeground = MutableStateFlow(inForeground)
    override val inForeground = _inForeground.asStateFlow()

    fun moveToBackground() { _inForeground.value = false }
    fun moveToForeground() { _inForeground.value = true }
}

/**
 * In the foreground from the process's first activity start to its last activity stop. Construct on
 * the main thread.
 */
class ProcessLifecycleForegroundSource : AppForegroundSource {
    private val _inForeground = MutableStateFlow(false)
    override val inForeground = _inForeground.asStateFlow()

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { _inForeground.value = true }
            override fun onStop(owner: LifecycleOwner) { _inForeground.value = false }
        })
    }
}
