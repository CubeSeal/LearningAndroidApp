package com.example.learning.departures

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * A Transport for NSW mode "roundel": a solid, brand-coloured circle bearing the mode's letter
 * (orange "T" for trains, blue "B" for buses), so the departure's mode reads at a glance.
 */
@Composable
internal fun ModeRoundel(mode: TransitMode) {
    val (color, letter, description) = when (mode) {
        TransitMode.TRAIN -> Triple(Color(0xFFF6891F), "T", "Train")   // Sydney Trains orange
        TransitMode.BUS -> Triple(Color(0xFF00B5EF), "B", "Bus")       // TfNSW bus blue
        TransitMode.OTHER -> Triple(Color(0xFF6D6E71), "", "Other transport")
    }
    Box(
        modifier = Modifier
            .size(28.dp)
            .background(color, CircleShape)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter,
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

