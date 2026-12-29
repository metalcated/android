package dev.metalcated.mirador.model

import dev.metalcated.mirador.background.NotificationPermission
import dev.metalcated.mirador.core.BackupReview
import dev.metalcated.mirador.core.FilterProblem
import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.core.MailFilter
import dev.metalcated.mirador.core.MailRule
import dev.metalcated.mirador.core.MailThread
import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.core.Person
import dev.metalcated.mirador.core.RuleCondition
import dev.metalcated.mirador.core.RuleField
import dev.metalcated.mirador.core.RuleHow
import dev.metalcated.mirador.core.RuleOffer
import dev.metalcated.mirador.core.SuggestedCondition
import dev.metalcated.mirador.engine.MailEngine
import dev.metalcated.mirador.model.FakeEngine.Companion.gmail
import dev.metalcated.mirador.model.FakeEngine.Companion.imap
import dev.metalcated.mirador.model.FakeEngine.Companion.message
import dev.metalcated.mirador.model.FakeEngine.Companion.model
import dev.metalcated.mirador.model.FakeEngine.Companion.row
import dev.metalcated.mirador.model.FilterEngine.Companion.filter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mail filters: their list, their page, what they do to mail already there and to what came while the app was closed (iOS: FiltersTests). */
class FilterTest {
    private fun engine() = FilterEngine(FakeEngine(listOf(gmail, imap)))

    /** Its waits pass at once; a toast stays until a test looks at it. */
    private fun started(engine: FilterEngine, scope: TestScope): AppModel = model(engine, scope).also {
        it.filterSleep = {}
        it.toastSleep = { awaitCancellation() }
        it.start()
        it.showFilters()
        engine.calls.clear()
    }

    private val AppModel.form get() = state.value.filterForm
    private val AppModel.told get() = state.value.toast?.what
    private fun AppModel.ids(account: String = "g1") = state.value.filters[account]?.map { it.id }

    /** A new filter for Gmail, from [from], that stars. */
    private fun AppModel.write(from: String = "ana@example.com"): FilterForm {
        newFilter("g1")
        return form!!.also {
            it.type(it.lines[0], from)
            it.turn(FilterAction.Star, true)
        }
    }

    // The page

    @Test fun aNewFilterStartsWithOneEmptyFromAndTheCursorInIt() = runTest {
        val model = started(engine(), this)
        model.newFilter("g1")
        val form = model.form!!
        assertEquals(listOf(FilterField.From), form.lines.map { it.field })
        assertEquals(form.lines[0].id, form.focus)
        assertEquals("", form.query)
        // An empty From is there already.
        assertFalse(FilterField.From in form.addable())
        assertTrue(FilterField.From in form.addable(isException = true))
        form.type(form.lines[0], "ana")
        assertTrue(FilterField.From in form.addable())
    }

    @Test fun valuesOnALineAreOrAndLinesAreAnd() = runTest {
        val form = started(engine(), this).run { newFilter("g1"); form!! }
        form.remove(form.lines[0])
        form.add(FilterField.Subject)
        form.type(form.lines[0], "invoice,")
        assertEquals(listOf("invoice"), form.lines[0].values)
        assertEquals("", form.lines[0].typed)
        // Typed and not yet a tag, it counts.
        form.type(form.lines[0], "receipt")
        form.add(FilterField.Subject)
        form.type(form.lines[1], "december")
        assertEquals("subject:invoice OR subject:receipt subject:december", form.query)
        form.keep(form.lines[0])
        form.add(FilterField.Words, isException = true)
        form.add(FilterField.Attachment)
        assertFalse(FilterField.Words in form.addable(isException = true) || FilterField.Attachment in form.addable() || FilterField.Attachment in form.addable(isException = true))
        form.type(form.lines[2], "no reply")
        assertEquals("subject:invoice OR subject:receipt subject:december has:attachment -\"no reply\"", form.query)
        // Backspace takes the last value only when nothing is typed.
        assertFalse(form.removeLast(form.lines[1]))
        assertTrue(form.removeLast(form.lines[0]))
        assertEquals(listOf("invoice"), form.lines[0].values)
    }

    @Test fun aFilterMadeFromAMailIsForItsSender() = runTest {
        val engine = engine()
        val model = started(engine, this)
        val key = ThreadKey("g1", "t1")
        val mine = message("m2", from = Person("Ana", "ana@gmail.com"))
        engine.base.threads["t1"] = MailThread("t1", listOf(message("m1", from = Person("Parcelo", "track@parcelo.example.com")), mine))
        val row = row("t1", "g1").copy(subject = "Re: Your parcel arrives tomorrow")
        model._state.value = model._state.value.copy(
            opened = mapOf(key to OpenedThread(row, engine.base.threads["t1"]!!.messages), ThreadKey("g1", "t2") to OpenedThread(row, listOf(mine))),
        )
        // Nobody else wrote in the other.
        assertNull(model.state.value.filterSource(ThreadKey("g1", "t2")))
        assertNull(model.state.value.filterSource(ThreadKey("g1", "t3")))

        model.newFilterLike(key)
        val form = model.form!!
        assertEquals("from:track@parcelo.example.com", form.query)
        assertEquals(listOf("Your", "parcel", "arrives", "tomorrow"), form.source!!.words.words)

        val (from, subject) = form.lines
        form.toggleDomain(from)
        assertEquals(listOf("@parcelo.example.com"), from.values)
        assertEquals("from:@parcelo.example.com", form.query)
        assertTrue(form.takesDomain(from))
        form.toggleDomain(from)
        assertEquals(listOf("track@parcelo.example.com"), from.values)
        assertFalse(form.takesDomain(from))

        form.type(subject, "delivered")
        form.keep(subject)
        form.tap(2, subject)
        form.tap(1, subject)
        // The words tapped are one value, beside those written.
        assertEquals(listOf("delivered", "parcel arrives"), subject.values)
        assertEquals(1..2, form.picked(subject))
        form.tap(1, subject)
        form.tap(2, subject)
        assertEquals(listOf("delivered"), subject.values)
    }

    @Test fun anyoneAtTheDomainTakesOnlyTheSendersPlace() {
        val form = FilterForm("g1", hasLabels = true, source = FilterSource("ana@mail.com", "Hello"))
        val from = form.lines[0]
        form.type(from, "bo@example.com, ")
        form.type(from, "cy@example.com")
        form.toggleDomain(from)
        // What was being typed is kept too.
        assertEquals(listOf("@mail.com", "bo@example.com", "cy@example.com"), from.values)
        assertEquals("", from.typed)
        form.toggleDomain(from)
        assertEquals(listOf("ana@mail.com", "bo@example.com", "cy@example.com"), from.values)
        // The sender was taken away: the domain is added.
        form.remove("ana@mail.com", from)
        form.toggleDomain(from)
        assertEquals(listOf("bo@example.com", "cy@example.com", "@mail.com"), from.values)
        // Typed by hand, in any case, it is the same; the domain alone is not.
        form.remove("@mail.com", from)
        form.type(from, "mail.com")
        assertFalse(form.takesDomain(from))
        form.type(from, "@Mail.com")
        assertTrue(form.takesDomain(from))
    }

    @Test fun whatIsWrittenHoldsItsSheetOpen() {
        val made = FilterForm("g1", hasLabels = true, source = FilterSource("ana@mail.com", "Hello"))
        assertFalse(made.isChanged)
        // An empty line is nothing to lose.
        made.add(FilterField.Body)
        assertFalse(made.isChanged)
        made.type(made.lines.last(), "x")
        assertTrue(made.isChanged)
        made.type(made.lines.last(), "")
        assertFalse(made.isChanged)
        made.turn(FilterAction.Star, true)
        assertTrue(made.isChanged)

        val kept = FilterForm("g1", hasLabels = true, filter = filter("from:cleo").copy(markRead = true))
        assertFalse(kept.isChanged)
        kept.compare(kept.lines[0], RuleHow.PATTERN)
        assertTrue(kept.isChanged)
    }

    @Test fun aFilterOpenedAndSavedKeepsItsSearchAsItWas() = runTest {
        val engine = engine()
        // Not how it would be written here.
        engine.lists["g1"] = listOf(filter("subject:(a) from:\"ana\" since:15 March 2026 OR -x", id = "f1"))
        val model = started(engine, this)
        model.editFilter("g1", "f1")
        val form = model.form!!
        form.turn(FilterAction.Read, true)
        model.saveFilter(form)
        assertEquals("save g1 f1 subject:(a) from:\"ana\" since:15 March 2026 OR -x", engine.calls.last())
        assertTrue(engine.lists["g1"]!!.single().markRead)
        assertEquals(5L, engine.lists["g1"]!!.single().madeMs)
        assertEquals(Toast.What.FilterSaved(isNew = false), model.told)
        assertNull(model.form)
    }

    @Test fun aLineComparesAndMailCanMatchAnyOfThem() = runTest {
        val model = started(engine(), this)
        model.newFilter("g1")
        val form = model.form!!
        form.type(form.lines[0], "shop.example")
        form.keep(form.lines[0])
        form.compare(form.lines[0], RuleHow.AT)
        // A tag stays one.
        assertEquals(listOf("shop.example"), form.lines[0].values)
        form.add(FilterField.Subject)
        form.type(form.lines[1], "order")
        form.keep(form.lines[1])
        form.compare(form.lines[1], RuleHow.PATTERN)
        // What becomes a pattern is written on, and has its commas.
        assertEquals("order", form.lines[1].typed)
        assertEquals(form.lines[1].id, form.focus)
        form.type(form.lines[1], "order #\\d{2,3}")
        assertEquals(listOf("order #\\d{2,3}"), form.lines[1].all)
        assertEquals("order #\\d{2,3}", form.lines[1].typed)
        form.add(FilterField.From, isException = true)
        form.type(form.lines[2], "ana")
        form.matchAny(true)
        val rule = MailRule(
            any = true,
            `when` = listOf(RuleCondition(RuleField.FROM, RuleHow.AT, listOf("shop.example")), RuleCondition(RuleField.SUBJECT, RuleHow.PATTERN, listOf("order #\\d{2,3}"))),
            unless = listOf(RuleCondition(RuleField.FROM, RuleHow.HAS, listOf("ana"))),
        )
        assertEquals(FilterMatch("", rule), form.match)
        form.turn(FilterAction.Star, true)
        assertEquals(rule, form.made(emptyList()).rule)
        assertEquals("", form.made(emptyList()).query)
        // One condition left is all of them and any of them.
        form.remove(form.lines[1])
        assertFalse(form.match.rule!!.any)
        form.compare(form.lines[0], RuleHow.HAS)
        assertEquals(FilterMatch("from:shop.example -from:ana"), form.match)
    }

    @Test fun aLineTurnedAroundKeepsWhatIsInIt() = runTest {
        val model = started(engine(), this)
        model.newFilter("g1")
        val form = model.form!!
        form.type(form.lines[0], "ana, ben,")
        form.compare(form.lines[0], RuleHow.HAS_NOT)
        assertEquals(listOf("ana", "ben"), form.lines[0].all)
        assertEquals(MailRule(any = false, `when` = listOf(RuleCondition(RuleField.FROM, RuleHow.HAS_NOT, listOf("ana", "ben"))), unless = emptyList()), form.match.rule)
        // A pattern turned around is still one: it does not go back in the field.
        form.add(FilterField.Subject)
        form.compare(form.lines[1], RuleHow.PATTERN)
        form.type(form.lines[1], "a|b")
        form.keep(form.lines[1])
        form.compare(form.lines[1], RuleHow.PATTERN_NOT)
        assertEquals(listOf("a|b"), form.lines[1].values)
        assertEquals("", form.lines[1].typed)
        // No attachment: there is no field to put the cursor in.
        form.add(FilterField.Attachment)
        form.focus = null
        form.compare(form.lines[2], RuleHow.HAS_NOT)
        assertNull(form.focus)
        assertEquals(RuleCondition(RuleField.ATTACHMENT, RuleHow.HAS_NOT, emptyList()), form.match.rule!!.`when`[2])
    }

    @Test fun theFiltersAreReadAgainOnceALabelTheyNameIsRenamed() = runTest {
        val engine = engine()
        fun to(label: String) = listOf(filter("from:cleo", id = "f1").copy(labelIds = listOf(label)))
        engine.lists["g1"] = to("L1")
        // The engine's filters follow the rename, whose label has another id then.
        val server = object : MailEngine by engine {
            override fun renameLabel(accountId: String, labelId: String, name: String) {
                engine.lists[accountId] = to(name)
            }
        }
        val model = model(server, this)
        model.start()
        model.showFilters()
        assertEquals(listOf("L1"), model.state.value.filters["g1"]!!.single().labelIds)
        assertTrue(model.renameLabel(MailLabel("L1", "Travel", 0), "Trips", "g1"))
        assertEquals(listOf("Trips"), model.state.value.filters["g1"]!!.single().labelIds)
    }

    @Test fun aRuleOpenedAndSavedStaysTheSame() = runTest {
        val engine = engine()
        val rule = MailRule(any = true, `when` = listOf(RuleCondition(RuleField.BODY, RuleHow.HAS, listOf("due")), RuleCondition(RuleField.WORDS, RuleHow.HAS, listOf("a b"))), unless = emptyList())
        engine.lists["g1"] = listOf(filter("", id = "f1").copy(rule = rule))
        val model = started(engine, this)
        model.editFilter("g1", "f1")
        val form = model.form!!
        assertTrue(form.any)
        form.turn(FilterAction.Read, true)
        model.saveFilter(form)
        assertEquals(rule, engine.lists["g1"]!!.single().rule)
        assertTrue(engine.lists["g1"]!!.single().markRead)
        // Undo after it is deleted brings the rule back too.
        model.deleteFilter("g1", "f1")
        model.undoToast()
        assertEquals(rule, engine.lists["g1"]!!.single().rule)
    }

    @Test fun aFilterIsMadeFromARowWithoutOpeningIt() = runTest {
        val engine = engine()
        val alike = SuggestedCondition(RuleOffer.SUBJECT_LIKE, RuleCondition(RuleField.SUBJECT, RuleHow.PATTERN, listOf("Order #\\d+")))
        val tag = SuggestedCondition(RuleOffer.TAG, RuleCondition(RuleField.SUBJECT, RuleHow.HAS, listOf("[shop]")))
        fun sender(address: String) = SuggestedCondition(RuleOffer.SENDER, RuleCondition(RuleField.FROM, RuleHow.IS, listOf(address)))
        engine.offered["t1"] = listOf(sender("mira@example.com"), tag, alike)
        engine.offered["t2"] = listOf(sender("bo@example.com"))
        engine.fits = true
        engine.base.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(row("t1", "g1").copy(subject = "Order #12"), row("t2", "g1").copy(senderAddress = gmail.email, subject = "Re: Lunch"))
        val model = started(engine, this)
        val key = ThreadKey("g1", "t1")
        assertTrue(model.state.value.canFilterLike(key, Mailbox.Inbox))
        assertFalse(model.state.value.canFilterLike(key, Mailbox.Drafts))
        model.newFilterLike(key)
        val form = model.form!!
        assertEquals("from:mira@example.com", form.query)
        assertEquals(true, form.fits)
        // The sender is there already.
        assertEquals(listOf(tag, alike), form.offers)

        // What is offered takes the subject's empty line, or a line of its own before the exceptions, and goes again.
        form.add(FilterField.Words, isException = true)
        form.toggle(alike)
        assertTrue(form.takes(alike))
        assertEquals(RuleHow.PATTERN, form.lines[1].how)
        form.toggle(tag)
        assertEquals(listOf(FilterField.From, FilterField.Subject, FilterField.Subject, FilterField.Words), form.lines.map { it.field })
        form.toggle(alike)
        assertEquals(listOf(listOf("[shop]")), form.wanted.filter { it.field == FilterField.Subject }.map { it.values })
        form.toggle(tag)
        assertFalse(form.takes(tag))
        // The subject's words can be tapped again.
        assertTrue(form.isSuggested(form.wanted.single { it.field == FilterField.Subject }))
        model.closeFilterForm(form)

        // The user wrote last: the engine knows who else did.
        assertNull(model.state.value.filterSource(ThreadKey("g1", "t2")))
        assertTrue(model.state.value.canFilterLike(ThreadKey("g1", "t2"), Mailbox.Inbox))
        assertFalse(model.state.value.canFilterLike(ThreadKey("g1", "t2"), Mailbox.Sent))
        model.newFilterLike(ThreadKey("g1", "t2"))
        assertEquals("from:bo@example.com", model.form!!.query)
        assertEquals("Lunch", model.form!!.source!!.words.words.single())
    }

    @Test fun aPatternThatCannotBeReadIsSaidUnderIt() = runTest {
        val engine = engine()
        engine.problems["SUBJECT PATTERN (a"] = FilterProblem.BadPattern("(a", "unclosed group")
        val model = started(engine, this)
        model.newFilter("g1")
        val form = model.form!!
        form.remove(form.lines[0])
        form.add(FilterField.Subject)
        form.compare(form.lines[0], RuleHow.PATTERN)
        form.type(form.lines[0], "(a")
        assertEquals("unclosed group", form.badPattern?.why)
        assertEquals(FilterCount.Unknown, form.count)
        assertTrue(engine.calls.isEmpty())
        form.turn(FilterAction.Star, true)
        model.saveFilter(form)
        assertEquals(FilterRefusal.BadPattern, form.refusal)
        assertEquals("unclosed group", form.badPattern?.why)
        form.type(form.lines[0], "(a)")
        assertNull(form.badPattern)
        assertNull(form.refusal)
        // Only the newest mail was tried.
        engine.foundAll = false
        engine.matching["SUBJECT PATTERN (ab)"] = 4u
        form.type(form.lines[0], "(ab)")
        assertEquals(FilterCount.Known(4, isAll = false), form.count)
        model.showCaught(form)
        assertTrue(form.caught!!.hasMore)
    }

    // What it does

    @Test fun aFolderTakesMailOutOfTheInboxAndLabelsAreSeveral() = runTest {
        val folders = FilterForm("i1", hasLabels = false)
        folders.turn(FilterAction.Archive, true)
        folders.pick("L1")
        folders.pick("L2")
        assertEquals("L2", folders.made(emptyList()).moveTo)
        assertFalse(folders.made(emptyList()).archive)
        assertTrue(folders.made(emptyList()).labelIds.isEmpty())
        folders.pick(null)
        assertTrue(folders.made(emptyList()).archive)

        val labels = FilterForm("g1", hasLabels = true)
        labels.pick("L1")
        labels.pick("L2")
        assertEquals(listOf("L1", "L2"), labels.made(emptyList()).labelIds)
        assertNull(labels.made(emptyList()).moveTo)
        labels.turn(FilterAction.Archive, true)
        labels.turn(FilterAction.Trash, true)
        val trash = labels.made(emptyList())
        assertTrue(trash.trash && !trash.archive && trash.labelIds.isEmpty())
        // Back as they were.
        labels.turn(FilterAction.Trash, false)
        assertEquals(listOf("L1", "L2"), labels.made(emptyList()).labelIds)
    }

    @Test fun aLabelThatIsGoneGoesOnlyOnceSaved() = runTest {
        val engine = engine()
        engine.lists["g1"] = listOf(filter("from:ana", id = "f1", labelIds = listOf("gone", "L1")), filter("from:bo", id = "f2", labelIds = listOf("L1")))
        val model = started(engine, this)
        val (first, second) = model.state.value.filters["g1"]!!
        assertTrue(model.state.value.isPlaceGone(first, "g1"))
        assertFalse(model.state.value.isPlaceGone(second, "g1"))
        model.editFilter("g1", "f1")
        assertEquals(listOf("gone", "L1"), model.form!!.places)
        model.saveFilter(model.form!!)
        assertEquals(listOf("L1"), engine.lists["g1"]!![0].labelIds)
        // Never said while the account's labels are not known.
        val unknown = model.state.value.copy(mailboxes = emptyMap())
        assertFalse(unknown.isPlaceGone(first, "g1"))
    }

    // The count

    @Test fun theSearchIsCountedOnceItRests() = runTest {
        val engine = engine()
        engine.matching["from:ana"] = 17u
        val model = started(engine, this)
        val rest = CompletableDeferred<Unit>()
        model.filterSleep = { rest.await() }
        model.newFilter("g1")
        val form = model.form!!
        assertEquals(FilterCount.Unknown, form.count)
        for (typed in listOf("a", "an", "ana")) form.type(form.lines[0], typed)
        assertEquals(FilterCount.Counting, form.count)
        rest.complete(Unit)
        assertEquals(listOf("count g1 from:ana"), engine.calls)
        assertEquals(FilterCount.Known(17), form.count)
        // The same search again, as a tag: nothing to ask.
        form.keep(form.lines[0])
        form.turn(FilterAction.Star, true)
        assertEquals(1, engine.calls.size)
    }

    @Test fun aCountForAnotherSearchIsDropped() = runTest {
        val engine = engine()
        engine.matching["from:ana"] = 17u
        engine.matching["from:bo"] = 3u
        val model = started(engine, this)
        model.newFilter("g1")
        val form = model.form!!
        engine.onNetwork = {
            // Changed while the first is on its way: only the second may show.
            form.type(form.lines[0], "bo")
            assertEquals(FilterCount.Known(3), form.count)
        }
        form.type(form.lines[0], "ana")
        assertEquals(FilterCount.Known(3), form.count)
        assertEquals("from:bo", form.query)
    }

    @Test fun nothingIsSaidOfASearchThatIsRefusedOrNotCounted() = runTest {
        val engine = engine()
        engine.problems["is:unread"] = FilterProblem.MatchesEverything
        val model = started(engine, this)
        model.newFilter("g1")
        val form = model.form!!
        form.remove(form.lines[0])
        form.add(FilterField.Words)
        form.type(form.lines[0], "is:unread")
        assertEquals(FilterCount.Unknown, form.count)
        assertTrue(engine.calls.isEmpty())
        engine.fail("count")
        form.type(form.lines[0], "invoice")
        assertEquals(FilterCount.Unknown, form.count)
        engine.matching["receipt"] = 900u
        form.type(form.lines[0], "receipt")
        assertEquals(FilterCount.Known(FilterCount.MOST), form.count)
    }

    @Test fun theMailItCatchesIsListedWithoutTheUsersOwn() = runTest {
        val engine = engine()
        engine.matching["from:ana@example.com"] = 60u
        engine.found = listOf(row("m:1"), row("m:2", labels = listOf("SENT")), row("m:3"))
        val model = started(engine, this)
        val form = model.write()
        model.showCaught(form)
        assertEquals(listOf("m:1", "m:3"), form.caught!!.rows!!.map { it.id })
        assertTrue(form.caught!!.hasMore)
        // What was counted is what shows: nothing is asked again.
        assertEquals(1, engine.calls.count { it.startsWith("count") })
        // Not counted: asked for now. Closed before it came, it does not open again.
        engine.fail("count")
        form.type(form.lines[0], "ana@example.com, bo")
        assertEquals(FilterCount.Unknown, form.count)
        engine.onNetwork = { closeCaught(form) }
        model.showCaught(form)
        assertNull(form.caught)
        engine.fail("count")
        model.showCaught(form)
        assertTrue(form.caught!!.failed)
    }

    // Refusals

    @Test fun eachRefusalIsSaidAndGoesAtTheNextChange() = runTest {
        val engine = engine()
        engine.problems["from:unread"] = FilterProblem.MatchesEverything
        engine.problems["from:gmail"] = FilterProblem.OnlyGmailKnows
        val model = started(engine, this)
        model.newFilter("g1")
        val form = model.form!!
        fun refused(): FilterRefusal? {
            model.saveFilter(form)
            return form.refusal
        }
        assertEquals(FilterRefusal.NeedsMatch, refused())
        assertEquals(1, form.refusals)
        assertEquals(FilterRefusal.NeedsMatch, refused())
        assertEquals(2, form.refusals)
        form.type(form.lines[0], "unread")
        assertNull(form.refusal)
        assertEquals(FilterRefusal.NeedsMatch, refused())
        form.type(form.lines[0], "gmail")
        assertEquals(FilterRefusal.CannotUse, refused())
        form.type(form.lines[0], "é".repeat(260))
        assertEquals(FilterRefusal.CannotUse, refused())
        form.type(form.lines[0], "ana")
        assertEquals(FilterRefusal.NeedsAction, refused())
        form.turn(FilterAction.Star, true)
        assertNull(form.refusal)
        engine.most = 0
        assertEquals(FilterRefusal.TooMany, refused())
        engine.most = 200
        engine.fail("save", MiradorException.Failed("No room."))
        assertEquals(FilterRefusal.NotSaved, refused())
        assertSame(form, model.form)
        assertTrue(engine.lists.isEmpty())
        assertNull(refused())
        assertEquals(1, engine.lists["g1"]!!.size)
    }

    // Saving, and the mail already there

    @Test fun aDoubleTapSavesOnce() = runTest {
        val engine = engine()
        val model = started(engine, this)
        val form = model.write()
        model.saveFilter(form)
        model.saveFilter(form)
        assertEquals(1, engine.calls.count { it.startsWith("save") })
        assertEquals(listOf("n1"), model.ids())
        assertEquals(Toast.What.FilterSaved(isNew = true), model.told)
        assertNull(model.form)
    }

    @Test fun appliedToMailAlreadyThereOnceSaved() = runTest {
        val engine = engine()
        engine.matching["from:ana@example.com"] = 3u
        engine.applied = 3u
        val model = started(engine, this)
        val form = model.write()
        form.alsoExisting = true
        engine.base.calls.clear()
        engine.onNetwork = {
            // The page is closed and the toast says it goes on.
            assertNull(model.form)
            assertEquals(Toast.What.FilterSaved(isNew = true, applying = true), model.told)
        }
        model.saveFilter(form)
        assertEquals(listOf("save g1 new from:ana@example.com", "apply g1 n1"), engine.calls.takeLast(2))
        assertEquals(Toast.What.FilterDone(3), model.told)
        assertTrue(engine.base.calls.toString(), engine.base.calls.any { it.startsWith("refreshMailbox g1") })
        assertTrue(engine.base.calls.any { it == "cachedCounts g1" })
    }

    @Test fun aFilterThatCouldNotBeAppliedStays() = runTest {
        val engine = engine()
        engine.matching["from:ana@example.com"] = 3u
        val model = started(engine, this)
        for (error in listOf(MiradorException.Offline(), MiradorException.Failed("The filter could not be applied."))) {
            val form = model.write()
            form.alsoExisting = true
            engine.fail("apply", error)
            model.saveFilter(form)
            assertEquals(Toast.What.FilterNotApplied, model.told)
        }
        assertEquals(2, engine.lists["g1"]!!.size)
        // Nothing matched any more once it was applied: no failure, only saved.
        val none = model.write()
        none.alsoExisting = true
        engine.calls.clear()
        model.saveFilter(none)
        assertTrue(engine.calls.any { it.startsWith("apply") })
        assertEquals(Toast.What.FilterSaved(isNew = true), model.told)
        // Nothing there matches: only saved.
        val form = model.write("bo")
        form.alsoExisting = true
        engine.calls.clear()
        model.saveFilter(form)
        assertFalse(engine.calls.any { it.startsWith("apply") })
        assertEquals(Toast.What.FilterSaved(isNew = true), model.told)
    }

    @Test fun anAccountGoneMeanwhileTakesItsFiltersAndTheirPage() = runTest {
        val engine = engine()
        engine.lists["g1"] = listOf(filter("from:ana", id = "f1"))
        val model = started(engine, this)
        val form = model.write()
        engine.base.accountList = listOf(imap)
        model.reloadAccounts()
        assertNull(model.form)
        assertNull(model.state.value.filters["g1"])
        engine.calls.clear()
        model.saveFilter(form)
        assertTrue(engine.calls.isEmpty())

        // Gone while its filter is being applied: nothing more is said.
        engine.base.accountList = listOf(gmail, imap)
        model.reloadAccounts()
        engine.matching["from:bo"] = 1u
        engine.applied = 1u
        val other = model.write("bo")
        other.alsoExisting = true
        engine.onNetwork = { model._state.value = model.state.value.copy(allAccounts = listOf(imap)) }
        model.saveFilter(other)
        assertNull(model.told)
    }

    // Deleting

    @Test fun undoPutsADeletedFilterBackInItsPlace() = runTest {
        val engine = engine()
        engine.lists["g1"] = listOf(filter("a", id = "f1"), filter("b", id = "f2"), filter("c", id = "f3"))
        val model = started(engine, this)
        model.editFilter("g1", "f2")
        model.deleteFilter("g1", "f2")
        assertNull(model.form)
        assertEquals(listOf("f1", "f3"), model.ids())
        assertEquals(Toast.What.FilterDeleted, model.told)
        // For its account, whatever is shown since.
        model.selectAccount("i1")
        model.undoToast()
        assertEquals(listOf("delete g1 f2", "save g1 new b", "move g1 n1 1"), engine.calls.filterNot { it.startsWith("count") || it.startsWith("sweep") })
        assertEquals(listOf("f1", "n1", "f3"), model.ids())
        assertEquals("b", model.state.value.filters["g1"]!![1].query)
    }

    @Test fun aFilterThatCouldNotBeDeletedIsBackAndSaysSo() = runTest {
        val engine = engine()
        engine.lists["g1"] = listOf(filter("a", id = "f1"), filter("b", id = "f2"))
        val model = started(engine, this)
        engine.fail("delete", MiradorException.Failed("No."))
        model.deleteFilter("g1", "f1")
        assertEquals(listOf("f1", "f2"), model.ids())
        assertNotNull(model.state.value.alert)
        assertNull(model.told)
        // The Undo that fails says so too.
        model.deleteFilter("g1", "f1")
        engine.fail("save", MiradorException.Failed("No."))
        model.undoToast()
        assertEquals(Toast.What.FilterNotSaved, model.told)
        assertEquals(listOf("f2"), model.ids())
    }

    // New mail, and a backup

    @Test fun whatCameWhileClosedIsFilteredOnceForEachAccount() = runTest {
        val engine = engine()
        engine.swept["g1"] = 2u
        val model = started(engine, this)
        engine.base.calls.clear()
        engine.fail("sweep")
        model.sweepFilters()
        model.sweepFilters()
        // The first try failed, offline: that account alone is asked again.
        assertEquals(listOf("sweep g1", "sweep i1", "sweep g1"), engine.calls)
        assertEquals(1, engine.base.calls.count { it == "refreshMailbox g1 ${Mailbox.Inbox.routeId}" })
        assertEquals(0, engine.base.calls.count { it.startsWith("refreshMailbox i1") })
        model.sweepFilters()
        assertEquals(3, engine.calls.size)
    }

    @Test fun anAccountTurnedOnAgainIsFilteredAgain() = runTest {
        val engine = engine()
        val model = started(engine, this)
        model.sweepFilters()
        assertTrue(model.turnOffAccountNow("g1"))
        model.turnOnAccountNow("g1")
        engine.calls.clear()
        model.sweepFilters()
        assertEquals(listOf("sweep g1"), engine.calls)
    }

    @Test fun mailFilteredAsItCameIsListedAgain() = runTest {
        val engine = engine()
        engine.sync = engine.sync.copy(changedThreads = listOf("t1"))
        val model = started(engine, this)
        val refreshed = "refreshMailbox g1 ${Mailbox.Inbox.routeId}"
        engine.base.calls.clear()
        model.checkForNewMail(canAsk = false)
        // Without filters, nothing was changed after the list.
        assertEquals(0, engine.base.calls.count { it == refreshed })
        engine.lists["g1"] = listOf(filter("a", id = "f1"))
        model.checkForNewMail(canAsk = false)
        assertEquals(1, engine.base.calls.count { it == refreshed })
        // Away, no list shows: it is listed on coming back.
        model.inBackground = true
        model.checkForNewMail(canAsk = false)
        assertEquals(1, engine.base.calls.count { it == refreshed })
    }

    @Test fun newMailNotifiesBeforeWhatWasFilteredIsListedAgain() = runTest {
        val engine = FilterEngine(FakeEngine(listOf(gmail)))
        engine.lists["g1"] = listOf(filter("a", id = "f1"))
        engine.sync = NotifyEngine.news(listOf("t1"))
        val notifier = FakeNotifier().apply { status = NotificationPermission.Allowed }
        val model = notifyingModel(engine, this, notifier)
        model.start()
        model.loadNotificationSettings()
        engine.base.calls.clear()
        val refreshed = "refreshMailbox g1 ${Mailbox.Inbox.routeId}"
        notifier.onPost = { assertFalse(refreshed in engine.base.calls) }
        model.checkForNewMail(canAsk = false)
        assertEquals(listOf("acct:g1:t1"), notifier.shown.map { it.id })
        assertTrue(refreshed in engine.base.calls)
    }

    @Test fun anImportedBackupsFiltersShow() = runTest {
        val engine = engine()
        val model = started(engine, this)
        assertEquals(emptyList<String>(), model.ids("i1"))
        model.importSettingsBackup(PendingBackupImport("Mirador Settings.json", "{}".encodeToByteArray(), BackupReview(emptyList(), emptyList(), emptyList())))
        assertEquals(listOf("b1"), model.ids("i1"))
        assertEquals(1, model.state.value.filterCount)
    }

    // The sample mail

    @Test fun theSampleCountsAndAppliesItsFilters() = runTest {
        val engine = SampleEngine()
        val work = SampleData.work.id
        assertEquals(2, engine.filters(work).size)
        assertEquals(1, engine.filters(SampleData.personal.id).size)
        assertEquals(1u, engine.count(work, "from:linear.app"))
        assertEquals(1u, engine.count(work, "from:@linear.app"))
        assertEquals(1u, engine.count(work, "subject:payout OR subject:nothing"))
        // The user's own message there is not one of them.
        assertEquals(6u, engine.count(work, "subject:\"website copy\""))
        val saved = engine.saveFilter(work, filter("from:linear.app", star = true, archive = true))
        assertEquals(1u, engine.applyFilter(work, saved))
        assertFalse(engine.cachedThreads(work, Mailbox.Inbox).any { it.id == "issues" })
        assertTrue(engine.cachedThreads(work, Mailbox.Starred).any { it.id == "issues" })
        assertEquals(FilterProblem.MatchesEverything, engine.filterProblem(work, filter("is:unread")))
        assertEquals(FilterProblem.OnlyGmailKnows, engine.filterProblem(work, filter("category:promotions")))
        assertEquals(FilterProblem.NoAction, engine.filterProblem(work, filter("a", star = false)))
    }

    private fun SampleEngine.count(accountId: String, query: String) = filterMatches(accountId, filter(query), 0u).count

    @Test fun theSampleReadsRules() = runTest {
        val engine = SampleEngine()
        val work = SampleData.work.id
        fun rule(vararg wanted: RuleCondition, any: Boolean = false, unless: List<RuleCondition> = emptyList()) =
            filter("").copy(rule = MailRule(any, wanted.toList(), unless))
        fun count(filter: MailFilter) = engine.filterMatches(work, filter, 0u).count
        val linear = RuleCondition(RuleField.FROM, RuleHow.AT, listOf("linear.app"))
        val copy = RuleCondition(RuleField.SUBJECT, RuleHow.PATTERN, listOf("website\\s+copy"))
        assertEquals(1u, count(rule(linear)))
        assertEquals(6u, count(rule(copy)))
        assertEquals(0u, count(rule(linear, copy)))
        assertEquals(7u, count(rule(linear, copy, any = true)))
        assertEquals(6u, count(rule(linear, copy, any = true, unless = listOf(linear))))
        assertTrue(engine.filterProblem(work, rule(copy.copy(values = listOf("(a")))) is FilterProblem.BadPattern)
        // All but those, and it is enough by itself.
        val all = count(rule(linear)) + count(rule(linear.copy(how = RuleHow.AT_NOT)))
        assertTrue(all > 1u)
        assertEquals(all, count(rule(copy)) + count(rule(copy.copy(how = RuleHow.PATTERN_NOT))))
        assertNull(engine.filterProblem(work, rule(linear.copy(how = RuleHow.AT_NOT))))
    }

    @Test fun theSamplesFiltersFollowARenamedLabel() {
        val engine = SampleEngine()
        val work = SampleData.work.id
        val finance = SampleData.labelId("Finance")
        assertTrue(engine.filters(work).any { finance in it.labelIds })
        engine.renameLabel(work, finance, "Money")
        val now = engine.filters(work).flatMap { it.labelIds }
        assertTrue(SampleData.labelId("Money") in now && finance !in now)
    }
}
