package com.riangle.nimbra.model

import com.riangle.nimbra.core.CategoryStyle
import com.riangle.nimbra.core.InboxCategories
import com.riangle.nimbra.core.InboxCategory
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Inbox categories per account: off until chosen, on Gmail too, and nothing moves on Gmail unless asked. */
@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesTest {
    private val choices = listOf(InboxCategory.PEOPLE, InboxCategory.FORUMS, InboxCategory.NEWSLETTERS)

    private fun FakeEngine.wrote() = calls.filter { it.startsWith("set") || it.startsWith("choose") }

    @Test fun everyInboxIsWholeUntilAStyleIsChosen() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        val state = model.state.value
        assertTrue(state.splits("g1").isEmpty())
        assertTrue(state.splits("i1").isEmpty())
        assertTrue("nothing is chosen for anyone", engine.wrote().isEmpty())
        assertFalse(state.categories.getValue("g1").sortOnGmail)
        assertFalse(state.sortsSender(ThreadKey("g1", "t1")))
    }

    @Test fun anImapAccountIsDividedOnceChosenAndWholeAgainOff() = runTest {
        val engine = FakeEngine(listOf(imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        model.setCategoryStyle("i1", CategoryStyle.CATEGORIES)
        assertEquals(InboxSplit.gmail, model.state.value.splits("i1"))
        model.setCategoryStyle("i1", CategoryStyle.IMPORTANT_OTHER)
        assertEquals(listOf(Mailbox.Priority, Mailbox.Other), model.state.value.splits("i1").map { it.mailbox })
        model.setCategoryStyle("i1", CategoryStyle.OFF)
        assertTrue(model.state.value.splits("i1").isEmpty())
    }

    @Test fun aCategoryNoLongerThereFallsBackToTheInbox() = runTest {
        val engine = FakeEngine(listOf(gmail))
        engine.divide("g1")
        val model = FakeEngine.model(engine, this)
        model.start()
        model.selectSplit(InboxSplit.PROMOTIONS)
        advanceUntilIdle()
        assertEquals(InboxSplit.PROMOTIONS.mailbox, model.state.value.inboxMailbox)
        model.setCategoryStyle("g1", CategoryStyle.OFF)
        advanceUntilIdle()
        assertNull(model.state.value.shownSplit)
        assertEquals(Mailbox.Inbox, model.state.value.inboxMailbox)
        assertNotNull(model.state.value.listings[ListingKey("g1", Mailbox.Inbox)])
    }

    @Test fun aRefusedChangeIsSaidAndNotShown() = runTest {
        val engine = FakeEngine(listOf(imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        engine.fail("setCategoryStyle", NimbraException.Invalid("No."))
        model.setCategoryStyle("i1", CategoryStyle.CATEGORIES)
        assertNotNull(model.state.value.alert)
        assertTrue(model.state.value.splits("i1").isEmpty())
    }

    @Test fun choosingAStyleNeverSortsOnGmail() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        for (style in CategoryStyle.entries) model.setCategoryStyle("g1", style)
        model.setImportantOnly("g1", true)
        assertFalse(engine.calls.any { it.startsWith("setSortOnGmail") })
        // Not for an account that is not Gmail's, either.
        model.setSortsOnGmail("i1", true)
        assertFalse(engine.calls.any { it.startsWith("setSortOnGmail") })
        model.setSortsOnGmail("g1", true)
        assertEquals(listOf("setSortOnGmail g1 true"), engine.calls.filter { it.startsWith("setSortOnGmail") })
    }

    @Test fun importantOnlyIsTheAccountsOwn() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        model.setImportantOnly("g1", true)
        assertTrue(model.state.value.categories.getValue("g1").importantOnly)
        assertFalse(model.state.value.categories.getValue("i1").importantOnly)
    }

    @Test fun aSenderIsPutInACategoryAndTheToastClaimsNoMoveOnGmail() = runTest {
        for ((account, onGmail) in listOf(gmail to true, imap to false)) {
            val engine = FakeEngine(listOf(account))
            engine.categories[account.id] = InboxCategories(CategoryStyle.CATEGORIES, onGmail, false, choices)
            engine.cached[ListingKey(account.id, Mailbox.Inbox)] = listOf(row("t1"))
            val model = FakeEngine.model(engine, this)
            model.start()
            advanceUntilIdle()
            val key = ThreadKey(account.id, "t1")
            assertTrue(model.state.value.sortsSender(key))
            val sorting = model.senderSorting(key)!!
            assertEquals("mira@example.com", sorting.address)
            assertNull(sorting.chosen)
            model.chooseCategory(sorting, InboxCategory.NEWSLETTERS)
            assertEquals(Toast.What.SenderSorted("Mira", InboxCategory.NEWSLETTERS, onGmail, CategoryStyle.CATEGORIES), model.state.value.toast?.what)
            assertEquals(InboxCategory.NEWSLETTERS, model.senderSorting(key)!!.chosen)
            model.chooseCategory(sorting, null)
            assertNull(model.senderSorting(key)!!.chosen)
        }
    }

    @Test fun aRefusedSenderIsNotSaidToBeMoved() = runTest {
        val engine = FakeEngine(listOf(imap))
        engine.categories["i1"] = InboxCategories(CategoryStyle.CATEGORIES, false, false, choices)
        engine.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1"))
        val model = FakeEngine.model(engine, this)
        model.start()
        val sorting = model.senderSorting(ThreadKey("i1", "t1"))!!
        engine.fail("chooseSenderCategory", NimbraException.Offline())
        model.chooseCategory(sorting, InboxCategory.PEOPLE)
        assertNull(model.state.value.toast)
    }

    @Test fun aCategoryCountsItsOwnLabels() = runTest {
        val engine = FakeEngine(listOf(gmail))
        engine.divide("g1")
        engine.counts["g1"] = listOf(LabelCount("INBOX", 9u, 20u), LabelCount("CATEGORY_PROMOTIONS", 4u, 8u), LabelCount("CATEGORY_UPDATES", 2u, 3u))
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        assertEquals(4, model.state.value.count(InboxSplit.PROMOTIONS.mailbox, "g1"))
        assertEquals(9, model.state.value.count(Mailbox.Inbox, "g1"))
    }

    @Test fun anAccountRemovedLeavesNoChoiceBehind() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        model.setCategoryStyle("i1", CategoryStyle.CATEGORIES)
        model.removeAccountNow("i1")
        assertNull(model.state.value.categories["i1"])
    }

    // Focused and Other

    /** Two accounts whose inboxes both list t1 from Mira (Focused) and t2 (Other). */
    private fun halved(vararg accounts: com.riangle.nimbra.core.Account) = FakeEngine(accounts.toList()).apply {
        halved = true
        for (account in accounts) {
            cached[ListingKey(account.id, Mailbox.Inbox)] = listOf(row("t1"), row("t2"))
            cached[ListingKey(account.id, Mailbox.Priority)] = listOf(row("t1"))
            cached[ListingKey(account.id, Mailbox.Other)] = listOf(row("t2"))
        }
    }

    @Test fun oneSwitchDividesEveryInboxAndItOpensOnFocused() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        assertEquals(Mailbox.Inbox, model.state.value.inboxMailbox)
        assertFalse(model.state.value.isInboxHalved)
        model.setFocusedInbox(true)
        advanceUntilIdle()
        val state = model.state.value
        assertTrue(state.focusedInbox && state.isInboxHalved)
        for (id in listOf("g1", "i1")) assertEquals(InboxSplit.halves, state.splits(id))
        assertEquals(InboxSplit.IMPORTANT, state.shownSplit)
        assertNotNull(state.listings[state.inboxKey])
        // Another account opens on Focused too, and the sidebar's Inbox comes back to it.
        model.selectSplit(InboxSplit.OTHER)
        assertEquals(Mailbox.Other, model.state.value.inboxMailbox)
        model.selectSplit(null)
        assertEquals(Mailbox.Priority, model.state.value.inboxMailbox)
        model.selectSplit(InboxSplit.OTHER)
        model.selectAccount("i1")
        assertEquals(InboxSplit.IMPORTANT, model.state.value.shownSplit)
        model.setFocusedInbox(false)
        advanceUntilIdle()
        assertEquals(Mailbox.Inbox, model.state.value.inboxMailbox)
        assertFalse(model.state.value.focusedInbox)
        assertNotNull(model.state.value.inboxListing)
    }

    @Test fun aSwitchThatWasRefusedGoesBack() = runTest {
        val engine = FakeEngine(listOf(imap))
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        engine.fail("setFocusedInbox", NimbraException.Invalid("No."))
        model.setFocusedInbox(true)
        assertFalse(model.state.value.focusedInbox)
        assertNotNull(model.state.value.alert)
        assertEquals(Mailbox.Inbox, model.state.value.inboxMailbox)
    }

    @Test fun oneAccountSetApartGivesTheWholeInboxBackToThemAll() = runTest {
        val model = FakeEngine.model(halved(gmail, imap), this)
        model.start()
        model.setInboxMergesAccounts(true)
        advanceUntilIdle()
        assertEquals(ListingKey.every(Mailbox.Priority), model.state.value.inboxKey)
        model.setCategoryStyle("i1", CategoryStyle.OFF)
        advanceUntilIdle()
        val state = model.state.value
        assertFalse(state.isInboxHalved)
        assertEquals(ListingKey.allInboxes, state.inboxKey)
        // The other one's halves are still there to pick.
        assertEquals(InboxSplit.halves, state.inboxSplits)
        assertNotNull(state.inboxListing)
    }

    @Test fun focusedCountsWhatIsInNoCategory() = runTest {
        val engine = halved(imap)
        engine.counts["i1"] = listOf(LabelCount("INBOX", 9u, 20u), LabelCount("CATEGORY_PERSONAL", 2u, 3u), LabelCount("CATEGORY_PROMOTIONS", 4u, 8u))
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        assertEquals(5, model.state.value.unreadCount(InboxSplit.IMPORTANT))
        assertEquals(4, model.state.value.unreadCount(InboxSplit.OTHER))
    }

    @Test fun theWholeInboxIsKeptUpToDateBehindFocused() = runTest {
        val engine = halved(imap)
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        val asked = engine.calls.size
        model.refresh(ListingKey("i1", Mailbox.Priority))
        val since = engine.calls.drop(asked).filter { it.startsWith("refreshMailbox") }
        assertTrue("$since", since.any { it.contains("inbox") } && since.any { it.contains("priority") })
        assertNotNull(model.upkeep.inboxCurrentSince["i1"])
    }

    @Test fun aSenderGoesToTheOtherHalfAndLeavesTheListAtOnce() = runTest {
        val engine = halved(imap)
        engine.categories["i1"] = InboxCategories(CategoryStyle.IMPORTANT_OTHER, false, false, listOf(InboxCategory.UPDATES, InboxCategory.FORUMS))
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        val key = ThreadKey("i1", "t1")
        assertTrue(model.state.value.movesSender(key, InboxSplit.IMPORTANT))
        engine.cached[ListingKey("i1", Mailbox.Priority)] = emptyList()
        model.alwaysShowIn(key, InboxSplit.OTHER)
        // Not until idle: the toast would be gone.
        runCurrent()
        assertEquals(InboxCategory.FORUMS, engine.senderCategories["mira@example.com"])
        assertEquals(emptyList<String>(), model.state.value.inboxListing?.threads?.map { it.id })
        assertEquals(
            Toast.What.SenderSorted("Mira", InboxCategory.FORUMS, false, CategoryStyle.IMPORTANT_OTHER),
            model.state.value.toast?.what,
        )
    }

    @Test fun aConversationOfSeveralIsNotMovedForOneOfThem() = runTest {
        val engine = halved(imap)
        engine.categories["i1"] = InboxCategories(CategoryStyle.IMPORTANT_OTHER, false, false, listOf(InboxCategory.UPDATES, InboxCategory.FORUMS))
        val two = listOf(com.riangle.nimbra.core.Person("Mira", "mira@example.com"), com.riangle.nimbra.core.Person("Jo", "jo@example.com"))
        engine.cached[ListingKey("i1", Mailbox.Priority)] = listOf(row("t1").copy(senders = two))
        val model = FakeEngine.model(engine, this)
        model.start()
        advanceUntilIdle()
        assertFalse(model.state.value.movesSender(ThreadKey("i1", "t1"), InboxSplit.IMPORTANT))
        assertTrue(model.state.value.sortsSender(ThreadKey("i1", "t1")))
    }
}
