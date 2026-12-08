package app.dalbit.player.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class VideoSurfaceTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun resized_surface_delivers_new_dimensions_to_current_callback() {
        val expanded = mutableStateOf(false)
        val events = java.util.concurrent.CopyOnWriteArrayList<Triple<Boolean, Int, Int>>()
        composeRule.setContent {
            val current = expanded.value
            VideoSurface(
                onSurfaceCreated = {},
                onSurfaceDestroyed = {},
                onSurfaceResized = { width, height -> events.add(Triple(current, width, height)) },
                modifier = Modifier.size(if (current) 192.dp else 128.dp, if (current) 144.dp else 96.dp),
            )
        }
        composeRule.waitUntil(5000) { events.isNotEmpty() }
        val initial = events.last()
        composeRule.runOnIdle { expanded.value = true }
        composeRule.waitUntil(5000) { events.any { it.first } }
        val resized = events.last { it.first }
        assertTrue(resized.second > initial.second)
        assertTrue(resized.third > initial.third)
    }
}
