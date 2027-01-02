package dev.metalcated.mirador.model

import dev.metalcated.mirador.background.NotificationPermission
import dev.metalcated.mirador.core.AllInboxesPage
import dev.metalcated.mirador.core.CategoryStyle
import dev.metalcated.mirador.core.InboxCategories
import dev.metalcated.mirador.core.InboxCategory
import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.core.SortedKind
import dev.metalcated.mirador.core.SyncResult
import dev.metalcated.mirador.core.ThreadPage
import dev.metalcated.mirador.core.ThreadRow
import dev.metalcated.mirador.engine.MailEngine
import dev.metalcated.mirador.model.FakeEngine.Companion.gmail
import dev.metalcated.mirador.model.FakeEngine.Companion.imap
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * All inboxes, Focused and Other kept up to date as each account's inbox is: by a background
 * refresh, by each account's own, and from the phone, not only once one of them is shown (iOS:
 * HalvesInBackgroundTests, MergedInboxRefreshTests).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HalvesInBackgroundTest {
    private val inbox = ListingKey("i1", Mailbox.Inbox)
    private val focused = ListingKey.every(Mailbox.Priority)
    private val other = ListingKey.every(Mailbox.Other)
    /** The mailboxes the server does not answer for. */
    private val refused = mutableSetOf<ListingKey>()

    // Every account's

    @Test fun aBackgroundCheckUpdatesFocusedAndOtherOfEveryAccount() = runTest {
        val (model, engine) = started(allowed = true)
        assertEquals(focused, model.state.value.inboxKey)
        arrive(engine, listOf(row("person"), row("offer", other = true)), notify = setOf("person"))
        val before = engine.base.calls.size
        assertTrue(model.runBackgroundRefresh(5.seconds))
        assertEquals(listOf("person"), ids(model, focused))
        assertEquals(listOf("offer"), ids(model, other))
        // From the accounts' own inboxes, not from a listing of every account's halves.
        assertFalse(engine.base.calls.drop(before).any { it.startsWith("everyMailbox") })
        // Other is there as it is shown, before any server answers.
        engine.base.failing["everyMailbox"] = MiradorException.Offline()
        model.selectSplit(InboxSplit.OTHER)
        advanceUntilIdle()
        assertEquals(listOf("offer"), model.state.value.inboxListing?.threads?.map { it.id })
    }

    @Test fun aBackgroundCheckUpdatesAllInboxes() = runTest {
        val (model, engine) = started(allowed = true, halved = false)
        assertEquals(ListingKey.allInboxes, model.state.value.inboxKey)
        arrive(engine, listOf(row("person"), row("offer", other = true)), notify = setOf("person"))
        assertTrue(model.runBackgroundRefresh(5.seconds))
        assertEquals(listOf("person", "offer"), ids(model, ListingKey.allInboxes))
    }

    /** Mail that notifies nobody (Other, with only important mail notified; notifications off) is in the lists all the same. */
    @Test fun whatDoesNotNotifyIsListedInTheBackgroundToo() = runTest {
        val (model, engine) = started()
        arrive(engine, listOf(row("offer", other = true)), notify = emptySet())
        val before = engine.base.calls.size
        assertTrue(model.runBackgroundRefresh(5.seconds))
        assertEquals(listOf("offer"), ids(model, other))
        assertEquals(emptyList<String>(), ids(model, focused))
        // Only the account the check found changes in, and once.
        assertEquals(listOf("refreshMailbox i1 inbox"), engine.base.calls.drop(before).filter { it.startsWith("refreshMailbox") })
        val after = engine.base.calls.size
        assertTrue(model.runBackgroundRefresh(5.seconds))
        assertFalse(engine.base.calls.drop(after).any { it.startsWith("refreshMailbox") })
    }

    @Test fun aSlowListingOfEveryAccountDoesNotHoldFocusedBack() = runTest {
        var listed: Pair<List<String>?, List<String>?>? = null
        lateinit var model: AppModel
        val (made, engine) = started { mailbox ->
            // Every account's is on its way: what is listed meanwhile.
            if (mailbox == Mailbox.Priority) listed = ids(model, focused) to ids(model, other)
        }
        model = made
        arrive(engine, listOf(row("person"), row("offer", other = true)), notify = emptySet())
        engine.base.every[Mailbox.Priority] = listOf(row("person"))
        model.refreshAll()
        assertEquals(listOf("person") to listOf("offer"), listed)
        assertEquals(listOf("person"), ids(model, focused))
    }

    @Test fun anOlderListingCannotOverwriteWhatAnAccountBrought() = runTest {
        var during: (() -> Unit)? = null
        val (model, engine) = started { during?.invoke() }
        engine.base.every[Mailbox.Priority] = listOf(row("stale"))
        during = {
            during = null
            arrive(engine, listOf(row("person")), notify = emptySet())
            runBlocking { model.refresh(inbox) }
        }
        model.refreshEvery(Mailbox.Priority)
        assertEquals(listOf("person"), ids(model, focused))
        // The next one is newer, and says what there is.
        engine.base.every[Mailbox.Priority] = listOf(row("newest"), row("person"))
        model.refreshEvery(Mailbox.Priority)
        assertEquals(listOf("newest", "person"), ids(model, focused))
    }

    /** The same for All inboxes, and its rows older than the account's own page stay. */
    @Test fun anOlderExpandedPageStillAddsRowsBeyondTheNewerOne() = runTest {
        var during: (() -> Unit)? = null
        val (model, engine) = started(halved = false) { during?.invoke() }
        val old = (1..45).map { row("old-$it", at = -it.toLong()) }
        engine.base.keptInboxRows = old
        engine.base.allInboxRows = old
        during = {
            during = null
            arrive(engine, listOf(row("new")) + old.take(29), more = "next", notify = emptySet())
            runBlocking { model.refresh(inbox) }
        }
        model.everyPerAccount[Mailbox.Inbox] = 60u
        model.refreshEvery(Mailbox.Inbox)
        assertEquals(listOf("new") + old.map { it.id }, ids(model, ListingKey.allInboxes))
    }

    /**
     * The inbox was read down to its oldest row: what a half had since then and the inbox does not
     * is gone, what is older stays, and the half offers no page it may not have.
     */
    @Test fun aHalfKeepsOnlyWhatIsOlderThanTheInboxRead() = runTest {
        val (model, engine) = started()
        engine.base.every[Mailbox.Priority] = listOf(row("gone", at = 6), row("older", at = 4), row("another", at = 3, account = "g1"))
        model.refreshEvery(Mailbox.Priority)
        assertEquals(listOf("gone", "older", "another"), ids(model, focused))
        arrive(engine, listOf(row("new", at = 10), row("offer", at = 5, other = true)), more = "next", notify = emptySet())
        model.refresh(inbox)
        assertEquals(listOf("new", "older", "another"), ids(model, focused))
        assertEquals(listOf("offer"), ids(model, other))
        for (key in listOf(focused, other)) assertNull(model.state.value.listings[key]?.nextPage)
    }

    @Test fun whatMovedToTheOtherHalfLeavesTheFirst() = runTest {
        val (model, engine) = started()
        arrive(engine, listOf(row("t")), notify = emptySet())
        model.refresh(inbox)
        assertEquals(listOf("t") to emptyList<String>(), ids(model, focused) to ids(model, other))
        arrive(engine, listOf(row("t", other = true)), notify = emptySet())
        model.refresh(inbox)
        assertEquals(emptyList<String>() to listOf("t"), ids(model, focused) to ids(model, other))
    }

    /** Archived here and not yet by the server: it does not come back with the next refresh. */
    @Test fun whatLeftAHalfStaysOut() = runTest {
        val (model, engine) = started()
        arrive(engine, listOf(row("t"), row("u")), notify = emptySet())
        model.refresh(inbox)
        model.noteLeft(ThreadKey("i1", "t"), listOf(focused))
        model.refresh(inbox)
        assertEquals(listOf("u"), ids(model, focused))
    }

    /** An account set apart has no halves: its mail is in neither list. */
    @Test fun anAccountThatIsNotDividedIsInNeitherHalf() = runTest {
        val (model, engine) = started()
        engine.base.categories["i1"] = InboxCategories(CategoryStyle.OFF, false, false, emptyList())
        model.loadMailboxes("i1")
        arrive(engine, listOf(row("t"), row("offer", other = true)), notify = emptySet())
        model.refresh(inbox)
        assertEquals(emptyList<String>() to emptyList<String>(), ids(model, focused) to ids(model, other))
    }

    @Test fun anAccountRemovedDoesNotComeBackWithItsInbox() = runTest {
        var during: (() -> Unit)? = null
        val (model, engine) = started { during?.invoke() }
        engine.base.every[Mailbox.Priority] = listOf(row("removed"))
        during = {
            during = null
            runBlocking { model.removeAccountNow("i1") }
        }
        model.refreshEvery(Mailbox.Priority)
        assertFalse(model.state.value.listings.any { (key, listing) -> key.accountId == "i1" || listing.threads.any { it.accountId == "i1" } })
    }

    // An account's

    /** The other half comes with the one shown, which does not wait for its own listing. */
    @Test fun anAccountsHalvesComeWithItsInbox() = runTest {
        val (model, engine) = started(merged = false)
        val key = ListingKey("i1", Mailbox.Priority)
        model.selectAccount("i1")
        model.selectSplit(InboxSplit.OTHER)
        model.selectSplit(null)
        advanceUntilIdle()
        assertEquals(key, model.state.value.inboxKey)
        arrive(engine, listOf(row("person"), row("offer", other = true)), notify = emptySet())
        // The half's own listing does not answer.
        refused += key
        model.refresh(key)
        assertEquals(listOf("person"), ids(model, key))
        assertEquals(listOf("offer"), ids(model, ListingKey("i1", Mailbox.Other)))
    }

    // From the phone

    /** A half listed by itself some time ago, and the inbox since: opened offline, it shows what the inbox has. */
    @Test fun aHalfIsReadFromTheInboxKept() = runTest {
        for (merged in listOf(false, true)) {
            val (model, engine) = started(merged = merged)
            model.selectAccount("i1")
            advanceUntilIdle()
            val kept = listOf(row("new", at = 10), row("offer", at = 9, other = true), row("seen", at = 5))
            val half = listOf(row("archived", at = 8), row("seen", at = 5), row("older", at = 2))
            engine.base.cached[inbox] = kept
            engine.base.allInboxRows = kept
            engine.base.cached[ListingKey("i1", Mailbox.Priority)] = half
            engine.base.every[Mailbox.Priority] = half
            engine.base.failing["refreshMailbox"] = MiradorException.Offline()
            engine.base.failing["everyMailbox"] = MiradorException.Offline()
            model.rowsChanged()
            advanceUntilIdle()
            assertEquals("merged $merged", listOf("new", "seen", "older"), model.state.value.inboxListing?.threads?.map { it.id })
        }
    }

    // Messages one by one

    @Test fun messagesOfTheHalfNotShownAreFetchedToo() = runTest {
        val (model, engine) = started()
        engine.settings = engine.settings.copy(conversations = false)
        model.loadPreferences()
        model.rowsChanged()
        advanceUntilIdle()
        assertTrue(model.state.value.listsMessages(Mailbox.Inbox) && model.state.value.inboxKey == focused)
        engine.base.messagePages[ListingKey("i1", Mailbox.Priority) to null] = ThreadPage(listOf(row("m:person")), null)
        engine.base.messagePages[ListingKey("i1", Mailbox.Other) to null] = ThreadPage(listOf(row("m:offer", other = true)), null)
        model.refreshAll()
        assertEquals(listOf("m:person"), ids(model, focused))
        assertEquals(listOf("m:offer"), ids(model, other))
    }

    // Which half

    /** As the engine's `View::holds`. */
    @Test fun aConversationIsInOneHalf() {
        val halves = mapOf(
            listOf("INBOX") to InboxSplit.IMPORTANT,
            listOf("INBOX", "CATEGORY_PERSONAL") to InboxSplit.IMPORTANT,
            listOf("INBOX", "CATEGORY_UPDATES") to InboxSplit.IMPORTANT,
            listOf("INBOX", "CATEGORY_PROMOTIONS") to InboxSplit.OTHER,
            listOf("INBOX", "CATEGORY_FORUMS") to InboxSplit.OTHER,
            listOf("INBOX", "CATEGORY_SOCIAL") to InboxSplit.OTHER,
            listOf("INBOX", "CATEGORY_PROMOTIONS", "CATEGORY_UPDATES") to InboxSplit.IMPORTANT,
            listOf("INBOX", "SHARED") to null,
            listOf("CATEGORY_PROMOTIONS") to null,
            listOf("SENT") to null,
        )
        for ((labels, half) in halves) assertEquals("$labels", listOfNotNull(half), InboxSplit.entries.filter { it.holdsHalf(labels) })
    }

    /** The demo's rows say the half they are in as the engine's do, where a choice put them too. */
    @Test fun theSampleNamesTheHalfItsMailIsIn() {
        val engine = SampleEngine()
        engine.setFocusedInbox(true)
        fun check() {
            for (id in engine.accounts().map { it.id }) {
                engine.refreshMailbox(id, Mailbox.Inbox)
                val kept = engine.cachedThreads(id, Mailbox.Inbox)
                for (half in InboxSplit.halves) {
                    assertEquals(engine.cachedThreads(id, half.mailbox).map { it.id }, kept.filter { half.holdsHalf(it.labels) }.map { it.id })
                }
            }
        }
        check()
        val account = engine.accounts().first { engine.cachedThreads(it.id, Mailbox.Priority).isNotEmpty() }.id
        val address = engine.cachedThreads(account, Mailbox.Priority).first().senderAddress!!
        engine.chooseSenderCategory(account, address, InboxCategory.FORUMS)
        check()
        for (kind in listOf(SortedKind.NEWSLETTERS, SortedKind.PROMOTIONS)) engine.setGoesToOther(kind, false)
        check()
    }

    // Fixtures

    /**
     * A Gmail and an IMAP account, every inbox in Focused and Other unless not [halved], [merged] as
     * on a phone or one account's at a time; both halves were shown, and are empty. [onEvery] runs
     * while every account's mailbox is on its way.
     */
    private suspend fun TestScope.started(
        merged: Boolean = true, halved: Boolean = true, allowed: Boolean = false, onEvery: (Mailbox) -> Unit = {},
    ): Pair<AppModel, NotifyEngine> {
        val engine = NotifyEngine(FakeEngine(listOf(gmail, imap)).apply { this.halved = halved })
        val watched = object : MailEngine by engine {
            override fun everyMailbox(mailbox: Mailbox, perAccount: UInt): AllInboxesPage =
                engine.everyMailbox(mailbox, perAccount).also { onEvery(mailbox) }

            override fun refreshMailbox(accountId: String, mailbox: Mailbox): ThreadPage =
                if (ListingKey(accountId, mailbox) in refused) throw MiradorException.Offline() else engine.refreshMailbox(accountId, mailbox)

            override fun allInboxes(perAccount: UInt): AllInboxesPage = engine.allInboxes(perAccount).also { onEvery(Mailbox.Inbox) }
        }
        val notifier = FakeNotifier().apply { if (allowed) status = NotificationPermission.Allowed }
        val model = notifyingModel(watched, this, notifier)
        model.setInboxMergesAccounts(merged)
        model.start()
        advanceUntilIdle()
        if (halved) {
            model.selectSplit(InboxSplit.OTHER)
            model.selectSplit(null)
            advanceUntilIdle()
        }
        // Notes where each account's mail is now.
        model.checkForNewMail(canAsk = false)
        return model to engine
    }

    /** The IMAP account's inbox has [rows] now. */
    private fun arrive(engine: NotifyEngine, rows: List<ThreadRow>, more: String? = null, notify: Set<String>) {
        val named = rows.filter { it.id in notify }
        engine.base.cached[inbox] = rows
        engine.base.pages[inbox] = ThreadPage(rows, more)
        engine.changes["i1"] = SyncResult("next", rows.map { it.id }, named.map { it.id }, named, 0u, notify = true, expired = false)
    }

    private fun row(id: String, at: Long = 20, account: String = "i1", other: Boolean = false): ThreadRow =
        FakeEngine.row(id, account = account, seconds = 1_800_000_000 + at)
            .copy(unread = true, labels = if (other) listOf("INBOX", "CATEGORY_PROMOTIONS") else listOf("INBOX"))

    private fun ids(model: AppModel, key: ListingKey): List<String>? = model.state.value.listings[key]?.threads?.map { it.id }
}
