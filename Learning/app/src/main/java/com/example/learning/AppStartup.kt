package com.example.learning

import android.util.Log
import com.example.learning.gtfsdb.GtfsValidation
import com.example.learning.platform.LocationSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Gets the app from launch to loaded: hands over the location permission (if granted) and provisions
 * the static DB. Runs in the application [scope], not an activity's, so a rotation mid-download
 * doesn't cancel it, and [start] is idempotent so the recreated activity starting again doesn't
 * bootstrap twice.
 */
class AppStartup(
    private val locationRepo: LocationSource,
    scope: CoroutineScope,
    private val bootstrap: suspend () -> GtfsValidation,
) {
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _loadError = MutableStateFlow<String?>(null)
    val loadError: StateFlow<String?> = _loadError.asStateFlow()

    private val job = scope.launch(start = CoroutineStart.LAZY) {
        when (val outcome = bootstrap()) {
            GtfsValidation.Ok -> _loaded.value = true
            is GtfsValidation.Invalid -> {
                Log.e("INIT", "DB bootstrap failed: ${outcome.reason}")
                _loadError.value = outcome.reason
            }
        }
    }

    fun start(locationGranted: Boolean) {
        if (locationGranted) locationRepo.onPermissionGranted()
        job.start()
    }
}
