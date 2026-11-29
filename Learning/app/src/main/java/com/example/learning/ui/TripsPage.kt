package com.example.learning.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.example.learning.AppViewModelProvider
import com.example.learning.departures.StopTimesRecord
import com.example.learning.departures.timeLabel
import com.example.learning.designsystem.BackHeader
import com.example.learning.designsystem.EmptyScreen
import com.example.learning.designsystem.LoadingScreen
import com.example.learning.trips.ScrollTarget
import com.example.learning.trips.TripHeader
import com.example.learning.trips.TripsNavEvent
import com.example.learning.trips.TripsViewModel
import java.time.LocalDate

@Composable
fun TripsScreen(
    navController: NavController,
    viewModel: TripsViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val stopTimesByTrip by viewModel.stopTimesRecord.collectAsStateWithLifecycle()
    val scrollTarget by viewModel.scrollTarget.collectAsStateWithLifecycle()
    val focusedIndex by viewModel.focusedIndex.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val tripHeader by viewModel.tripHeader.collectAsStateWithLifecycle()

    // Re-arm the ViewModel's "navigate once" latch each time this screen is shown.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onScreenResumed() }

    LaunchedEffect(Unit) {
        viewModel.navEvents.collect { event ->
            if (event is TripsNavEvent.PopBack) navController.popBackStack()
        }
    }

    Column {
        // Static header pinned above the scrolling stop list.
        BackHeader({ viewModel.onBackClicked() })
        tripHeader?.let { TripRouteHeader(it) }

        TripsList(
            stopTimesByTrip = stopTimesByTrip,
            focusedIndex = focusedIndex,
            today = today,
            scrollTarget = scrollTarget,
            onStopClick = { viewModel.onStopClicked(it) },
        )
    }
}

/** The Trips screen's static route-name header. */
@Composable
private fun TripRouteHeader(header: TripHeader) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            header.routeShortName,
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            header.routeLongName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TripsList(
    stopTimesByTrip: List<StopTimesRecord>?,
    focusedIndex: Int?,
    today: LocalDate,
    scrollTarget: ScrollTarget?,
    onStopClick: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(scrollTarget) {
        scrollTarget?.let { listState.scrollToItem(it.index, it.offset) }
    }

    if (stopTimesByTrip == null) {
        LoadingScreen("Loading trip information...")
    } else if (stopTimesByTrip.isEmpty()) {
        EmptyScreen("No stops found for this trip")
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp),
            state = listState
        ) {
            itemsIndexed(
                items = stopTimesByTrip,
                key = { _, item -> item.sequence }
            ) { index, item ->
                val isFocused = index == focusedIndex
                val (container, onContainer) = if (isFocused) {
                    MaterialTheme.colorScheme.secondaryContainer to
                            MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.surface to
                            MaterialTheme.colorScheme.onSurface
                }

                StopRow(
                    busStopRecord = item,
                    departureTime = timeLabel(item.departureTime, today),
                    isFirst = index == 0,
                    isLast = index == stopTimesByTrip.lastIndex,
                    isFocused = isFocused,
                    container = container,
                    onContainer = onContainer,
                    onStopClick = onStopClick
                )
            }
        }

    }
}

@Composable
private fun StopRow(
    busStopRecord: StopTimesRecord,
    departureTime: String,
    isFirst: Boolean,
    isLast: Boolean,
    isFocused: Boolean,
    container: Color,
    onContainer: Color,
    onStopClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(container)
            .height(IntrinsicSize.Min)
            // Focus the *globbed* stop (the station), not the raw platform id — getGlobbedStopById
            // keys off the globbed id, so passing a platform's own stop_id would never match.
            .clickable { onStopClick(busStopRecord.globbedStopId)}
    ) {
        // Rail spans the full row height including any padding
        Box(
            modifier = Modifier
                .width(40.dp)
                .fillMaxHeight()
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val centerX = size.width / 2
                drawLine(
                    color = onContainer.copy(alpha = 0.4f),
                    start = Offset(centerX, if (isFirst) size.height / 2 else 0f),
                    end = Offset(centerX, if (isLast) size.height / 2 else size.height),
                    strokeWidth = 2.dp.toPx()
                )
            }
            Box(
                modifier = Modifier
                    .size(if (isFocused) 14.dp else 10.dp)
                    .align(Alignment.Center)
                    .background(onContainer, CircleShape)
            )
        }

        // Content
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 12.dp, horizontal = 4.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                busStopRecord.stopName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Normal,
                color = onContainer
            )
            if (isFocused) {
                Text(
                    "Your stop",
                    style = MaterialTheme.typography.bodyMedium,
                    color = onContainer
                )
            }
        }

        // Trailing time
        Text(
            departureTime,
            style = MaterialTheme.typography.bodyMedium,
            color = onContainer,
            modifier = Modifier
                .padding(end = 16.dp)
                .align(Alignment.CenterVertically)
        )
    }
}
