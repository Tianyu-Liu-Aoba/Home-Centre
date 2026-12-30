package dev.homecentre

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w370dp-h360dp-mdpi")
class PlaybackControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun seekAndTransportActions(): Unit = with(compose) {
        val time = mutableStateOf(Playhead(30_000, 100_000, true))
        val actions = mutableListOf<String>()
        setContent {
            Column {
                PlayerControls(time.value, compact = false,
                    seek = { time.value = time.value.copy(position = it) },
                    previous = { actions.add("previous") },
                    toggle = { time.value = time.value.copy(playing = !time.value.playing) },
                    next = { actions.add("next") })
            }
        }
        onNodeWithContentDescription("Pause").performClick()
        onNodeWithContentDescription("Play").assertIsDisplayed()
        onNodeWithContentDescription("Previous").performClick()
        onNodeWithContentDescription("Next").performClick()
        onNodeWithContentDescription("Seek").performTouchInput { click(center) }
        runOnIdle {
            assertEquals(listOf("previous", "next"), actions)
            assertTrue(time.value.position in 49_000..51_000)
        }
    }
}
