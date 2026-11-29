package com.example.learning.filters

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The filters applied to the focused stop. One per app, not per screen: staging is per-screen, but
 * the committed set is shared by Home, the filter page and the saved-stops page.
 */
class FilterSelection {
    private val _selected = MutableStateFlow(emptySet<TransitFilterOptions>())
    val selected: StateFlow<Set<TransitFilterOptions>> = _selected.asStateFlow()

    // Promoted from the filter page so the Home row keeps showing them after deselection.
    private val _pinned = MutableStateFlow(emptySet<TransitFilterOptions>())
    val pinned: StateFlow<Set<TransitFilterOptions>> = _pinned.asStateFlow()

    /** Commit a chosen selection, pinning it so the Home row keeps it visible. */
    fun applyFilters(selected: Set<TransitFilterOptions>) {
        _selected.value = selected
        _pinned.update { it + selected }
    }

    /** A Home row tap. Doesn't pin — the option is already in the row. */
    fun toggle(option: TransitFilterOptions) {
        _selected.update { if (option in it) it - option else it + option }
    }

    /** Back to "show everything", with the row falling back to its base slice. */
    fun clear() {
        _selected.value = emptySet()
        _pinned.value = emptySet()
    }
}
