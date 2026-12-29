package dev.metalcated.mirador.app.phone

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone's sidebar: how wide it is, and where a finger leaves it. */
class PhoneSidebarTest {
    @Test fun theSidebarLeavesSomeOfThePageToTap() {
        val slim = SlimSidebarMeasures.width
        assertEquals(256.dp, phoneSidebarWidth(360.dp, slim))
        assertEquals(307.dp, phoneSidebarWidth(411.dp, slim))
        assertEquals(312.dp, phoneSidebarWidth(360.dp, 0.dp))
        // Never wider than the tablet's.
        assertEquals(320.dp, phoneSidebarWidth(411.dp, 0.dp))
        assertEquals(320.dp, phoneSidebarWidth(599.dp, slim))
    }

    @Test fun aSwipeEndsWhereItWasThrownElseAtTheNearerEnd() {
        assertTrue(PhoneSidebarState.settlesOut(progress = 0.1f, velocity = 3f))
        assertFalse(PhoneSidebarState.settlesOut(progress = 0.9f, velocity = -3f))
        assertTrue(PhoneSidebarState.settlesOut(progress = 0.6f, velocity = 0f))
        assertFalse(PhoneSidebarState.settlesOut(progress = 0.4f, velocity = 0.5f))
    }
}
