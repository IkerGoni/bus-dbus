package eus.busdonostia.app.ui.alerts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.displayDestination
import eus.busdonostia.app.domain.searchKey
import eus.busdonostia.app.ui.screens.EmptyAction
import eus.busdonostia.app.ui.screens.EmptyState
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.theme.DesignTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlertsEmptyState(
    favoriteStops: List<StopRow>,
    onOpenFavoriteStop: (String) -> Unit,
    onChooseStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EmptyState(
        title = stringResource(R.string.alerts_empty_title),
        body = stringResource(R.string.alerts_empty_body),
        actions = listOf(EmptyAction(stringResource(R.string.alerts_empty_cta), primary = true, onClick = onChooseStop)),
        modifier = modifier,
        footer = if (favoriteStops.isEmpty()) null else {
            {
                val nameCounts = remember(favoriteStops) { favoriteStops.groupingBy { searchKey(it.name) }.eachCount() }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
                ) {
                    Text(stringResource(R.string.home_favorites), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm, Alignment.CenterHorizontally)) {
                        favoriteStops.forEach { stop ->
                            val distinguishName = nameCounts.getValue(searchKey(stop.name)) > 1
                            // Homónimos por texto crudo; la etiqueta se normaliza solo al pintar.
                            val name = displayDestination(stop.name)
                            val destination = stop.mainDestination?.takeIf { distinguishName && it.isNotBlank() }
                            val label = destination?.let { stringResource(R.string.alerts_favorite_stop_direction, name, displayDestination(it)) }
                                ?: name
                            AssistChip(
                                onClick = { onOpenFavoriteStop(stop.stopId) },
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
                            )
                        }
                    }
                }
            }
        },
    )
}
