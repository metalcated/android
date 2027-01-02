package dev.metalcated.mirador.background

import android.content.ActivityNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which of Android's pages the battery button opens, and what it does where one is missing. */
class BatterySettingsTest {
    private val own = BatterySettings.Page("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL", ofMirador = true)
    private val all = BatterySettings.Page("android.settings.IGNORE_BATTERY_OPTIMIZATION_SETTINGS", ofMirador = false)
    private val info = BatterySettings.Page("android.settings.APPLICATION_DETAILS_SETTINGS", ofMirador = true)

    private fun tried(missing: Map<BatterySettings.Page, RuntimeException>): List<BatterySettings.Page> {
        val tried = mutableListOf<BatterySettings.Page>()
        BatterySettings.open(BatterySettings.pages(hasUnrestricted = true)) { page ->
            tried += page
            missing[page]?.let { throw it }
        }
        return tried
    }

    @Test fun miradorsOwnPageComesFirstWhereItHasTheChoice() {
        assertEquals(listOf(own, all, info), BatterySettings.pages(hasUnrestricted = true))
        assertEquals(listOf(all, info), BatterySettings.pages(hasUnrestricted = false))
    }

    @Test fun opensOnePageAndTheNextWhereAPhoneLeavesItOut() {
        assertEquals(listOf(own), tried(emptyMap()))
        assertEquals(listOf(own, all), tried(mapOf(own to ActivityNotFoundException())))
        assertEquals(listOf(own, all, info), tried(mapOf(own to SecurityException(), all to ActivityNotFoundException())))
        // None at all: nothing opens, and nothing breaks.
        assertEquals(listOf(own, all, info), tried(mapOf(own to ActivityNotFoundException(), all to ActivityNotFoundException(), info to ActivityNotFoundException())))
    }
}
