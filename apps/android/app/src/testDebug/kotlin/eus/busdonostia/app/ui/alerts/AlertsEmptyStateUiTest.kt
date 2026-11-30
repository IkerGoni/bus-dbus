package eus.busdonostia.app.ui.alerts

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AlertsEmptyStateUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun lasParadasHomonimasAbrenSuDetalleEnUnToque() {
        val openedStops = mutableListOf<String>()
        val first = StopRow("42", "Easo plaza", listOf("16"), mainDestination = "Boulevard", starred = true)
        val second = first.copy(stopId = "43", mainDestination = "Gros")
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent {
            BusDonostiaTheme {
                AlertsEmptyState(
                    favoriteStops = listOf(first, second),
                    onOpenFavoriteStop = { openedStops += it },
                    onChooseStop = {},
                )
            }
        }

        compose.onNodeWithText(first.stopId).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.alerts_favorite_stop_direction, second.name, second.mainDestination))
            .performClick()

        assertEquals(listOf(second.stopId), openedStops)
    }
}
