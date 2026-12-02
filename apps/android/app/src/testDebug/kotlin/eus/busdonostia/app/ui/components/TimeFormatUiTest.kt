package eus.busdonostia.app.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TimeFormatUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun arrivalMinutesTextFormateaMinutosYHorasEnCompose() {
        val cases = listOf(-1, 0, 1, 59, 60, 65, 95, 120, 125)
        compose.setContent {
            BusDonostiaTheme {
                Column {
                    cases.forEach { minutes ->
                        Text(
                            text = arrivalMinutesText(minutes),
                            modifier = Modifier.testTag("minutes-$minutes"),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val now = context.getString(R.string.minutes_now)
        compose.onNodeWithTag("minutes--1").assertTextEquals(now)
        compose.onNodeWithTag("minutes-0").assertTextEquals(now)
        compose.onNodeWithTag("minutes-1").assertTextEquals(context.getString(R.string.minutes_short, 1))
        compose.onNodeWithTag("minutes-59").assertTextEquals(context.getString(R.string.minutes_short, 59))
        compose.onNodeWithTag("minutes-60").assertTextEquals(context.getString(R.string.hours_short, 1))
        compose.onNodeWithTag("minutes-65").assertTextEquals(context.getString(R.string.hours_minutes_short, 1, 5))
        compose.onNodeWithTag("minutes-95").assertTextEquals(context.getString(R.string.hours_minutes_short, 1, 35))
        compose.onNodeWithTag("minutes-120").assertTextEquals(context.getString(R.string.hours_short, 2))
        compose.onNodeWithTag("minutes-125").assertTextEquals(context.getString(R.string.hours_minutes_short, 2, 5))
    }
}
