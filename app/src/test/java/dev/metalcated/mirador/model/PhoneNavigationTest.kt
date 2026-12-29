package dev.metalcated.mirador.model

import dev.metalcated.mirador.engine.EngineHost
import dev.metalcated.mirador.engine.OAuthConfig
import dev.metalcated.mirador.model.FakeEngine.Companion.gmail
import dev.metalcated.mirador.model.FakeEngine.Companion.imap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Settings › Appearance › Navigation: the choice, and what the Inbox lists with each. */
@OptIn(ExperimentalCoroutinesApi::class)
class PhoneNavigationTest {
    private fun model(engine: FakeEngine, settings: DeviceSettings, scope: TestScope) = AppModel(
        open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = FakeFunctions()) },
        scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
        device = Device(settings = settings),
    ).also { it.start() }

    @Test fun theSlimSidebarIsTheStartAndEachChoiceIsKept() = runTest {
        val settings = DeviceSettings()
        val model = model(FakeEngine(listOf(gmail)), settings, this)
        assertEquals(PhoneNavigation.SlimSidebar, model.state.value.phoneNavigation)
        assertTrue(model.state.value.sidebarAccounts)
        for (choice in PhoneNavigation.entries) {
            model.setPhoneNavigation(choice)
            assertEquals(choice, model(FakeEngine(listOf(gmail)), settings, this).state.value.phoneNavigation)
        }
        model.setSidebarAccounts(false)
        assertFalse(model(FakeEngine(listOf(gmail)), settings, this).state.value.sidebarAccounts)
        assertEquals(PhoneNavigation.SlimSidebar, PhoneNavigation.of("a later version's"))
    }

    @Test fun theFirstTimeTheSidebarOpensOnAllInboxes() = runTest {
        val settings = DeviceSettings()
        val model = model(FakeEngine(listOf(gmail, imap)), settings, this)
        model.openPhoneSidebar()
        assertTrue(model.state.value.showsEveryAccount)
        assertEquals(ListingKey.allInboxes, model.state.value.inboxKey)

        // From then on, where it was left.
        model.pickInSidebar("i1")
        assertEquals(ListingKey("i1", model.state.value.inboxMailbox), model.state.value.inboxKey)
        val again = model(FakeEngine(listOf(gmail, imap)), settings, this)
        again.openPhoneSidebar()
        assertFalse(again.state.value.showsEveryAccount)
        assertEquals("i1", again.state.value.inboxKey?.accountId)
        assertFalse(again.state.value.isInboxMerged)
    }

    @Test fun oneAccountHasNoAllInboxes() = runTest {
        val model = model(FakeEngine(listOf(imap)), DeviceSettings(), this)
        model.openPhoneSidebar()
        assertFalse(model.state.value.showsEveryAccount)
        assertEquals("i1", model.state.value.inboxKey?.accountId)
    }

    @Test fun withASecondAccountItOpensOnAllInboxesOnce() = runTest {
        val settings = DeviceSettings()
        model(FakeEngine(listOf(imap)), settings, this).openPhoneSidebar()
        val model = model(FakeEngine(listOf(gmail, imap)), settings, this)
        model.openPhoneSidebar()
        assertTrue(model.state.value.showsEveryAccount)
        assertTrue(model.state.value.isInboxMerged)
        model.pickInSidebar("i1")
        model.openPhoneSidebar()
        assertFalse(model.state.value.showsEveryAccount)
    }

    @Test fun pickingAllInboxesAndAnAccountMovesTheInboxAndTheSidebarTogether() = runTest {
        val settings = DeviceSettings()
        val model = model(FakeEngine(listOf(gmail, imap)), settings, this)
        model.openPhoneSidebar()
        model.pickInSidebar("g1")
        assertFalse(model.state.value.isInboxMerged)
        assertEquals(Place("g1", null, allInboxes = false), settings.place)
        model.pickInSidebar(null)
        assertTrue(model.state.value.isInboxMerged)
        assertTrue(model.state.value.showsEveryAccount)
        assertEquals(Place("g1", null, allInboxes = true), settings.place)
    }

    @Test fun fromTheBottomBarTheSidebarOpensOnWhatTheInboxListed() = runTest {
        val settings = DeviceSettings().apply { phoneNavigation = PhoneNavigation.BottomBar }
        val model = model(FakeEngine(listOf(gmail, imap)), settings, this)
        model.setInboxMergesAccounts(true)
        // An account's mailboxes were picked in Mailboxes, which leaves the Inbox every account's.
        model.setShowsEveryAccount(false)
        model.setPhoneNavigation(PhoneNavigation.Sidebar)
        assertTrue(model.state.value.showsEveryAccount)

        // One account's, picked in the Inbox's own menu.
        model.setPhoneNavigation(PhoneNavigation.BottomBar)
        model.setInboxMergesAccounts(true)
        model.showInboxOf("i1")
        model.setPhoneNavigation(PhoneNavigation.SlimSidebar)
        model.openPhoneSidebar()
        assertFalse(model.state.value.showsEveryAccount)
        assertEquals("i1", model.state.value.inboxKey?.accountId)

        // From one sidebar to the other nothing moves.
        model.setPhoneNavigation(PhoneNavigation.Sidebar)
        assertFalse(model.state.value.showsEveryAccount)
    }
}
