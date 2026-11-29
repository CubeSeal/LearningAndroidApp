package com.example.learning.filters

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.example.learning.departures.ModeRoundel

/**
 * The label content of a filter chip — a mode roundel for transport modes, otherwise the option's
 * text. Shared by the Home filter row, the FilterPage, and the saved-stop combos so all three render
 * filters identically.
 */
@Composable
internal fun FilterChipLabel(option: TransitFilterOptions) {
    when (option) {
        is TransitFilterOptions.TransportMode -> ModeRoundel(option.mode)
        else -> Text(option.filterLabel)
    }
}
