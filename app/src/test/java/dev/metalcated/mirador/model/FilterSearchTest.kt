package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.MailFilter
import dev.metalcated.mirador.core.MailRule
import dev.metalcated.mirador.core.RuleCondition
import dev.metalcated.mirador.core.RuleField
import dev.metalcated.mirador.core.RuleHow
import dev.metalcated.mirador.model.FilterField.Attachment
import dev.metalcated.mirador.model.FilterField.Body
import dev.metalcated.mirador.model.FilterField.Cc
import dev.metalcated.mirador.model.FilterField.File
import dev.metalcated.mirador.model.FilterField.From
import dev.metalcated.mirador.model.FilterField.Recipient
import dev.metalcated.mirador.model.FilterField.Subject
import dev.metalcated.mirador.model.FilterField.Text
import dev.metalcated.mirador.model.FilterField.To
import dev.metalcated.mirador.model.FilterField.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A filter's search as lines and back, and a subject's words to tap (iOS: FilterSearchTests). */
class FilterSearchTest {
    private fun line(field: FilterField, vararg values: String) = FilterLine(field, values.toList())
    private fun without(field: FilterField, vararg values: String) = FilterLine(field, values.toList(), isException = true)
    private fun search(query: String) = MailFilter("", query)
    private fun rule(any: Boolean = false, unless: List<RuleCondition> = emptyList(), vararg wanted: RuleCondition) = MailRule(any, wanted.toList(), unless)
    private fun condition(field: RuleField, how: RuleHow, vararg values: String) = RuleCondition(field, how, values.toList())

    /** [query] reads as [lines], which write it back the same. */
    private fun same(query: String, vararg lines: FilterLine) {
        assertEquals(query, lines.toList(), FilterSearch.read(query))
        assertEquals(query, FilterSearch.write(lines.toList()))
    }

    @Test fun whatASearchSaysIsReadAndWrittenBackTheSame() {
        same("from:ana@example.com", line(From, "ana@example.com"))
        same("from:@example.com OR from:ana@example.org", line(From, "@example.com", "ana@example.org"))
        same("to:team@example.com subject:invoice", line(To, "team@example.com"), line(Subject, "invoice"))
        same("subject:invoice OR subject:receipt subject:december", line(Subject, "invoice", "receipt"), line(Subject, "december"))
        same("from:\"Mira Kovač\" OR from:example.org", line(From, "Mira Kovač", "example.org"))
        same("subject:\"été à la mer\" réunion", line(Subject, "été à la mer"), line(Words, "réunion"))
        same("invoice OR \"order 2041\" has:attachment", line(Words, "invoice", "order 2041"), line(Attachment))
        same("parcel -late -\"no signature\"", line(Words, "parcel"), without(Words, "late", "no signature"))
        same("newer_than:7d in:work from:ana", line(Words, "newer_than:7d"), line(Words, "in:work"), line(From, "ana"))
        same("from:a OR subject:b to:c", line(Words, "from:a", "subject:b"), line(To, "c"))
        same("invoice -from:ana -from:\"Bo Lee\"", line(Words, "invoice"), without(From, "ana", "Bo Lee"))
        same("invoice -in:work -has:attachment", line(Words, "invoice"), without(Words, "in:work"), without(Attachment))
        same("cc:team filename:label.pdf", line(Cc, "team"), line(File, "label.pdf"))
        same("to:team OR cc:team invoice", line(Recipient, "team"), line(Words, "invoice"))
        same("-a OR -\"b c\"", line(Words, "-a", "-\"b c\""))
        same("in:\"Work/Old mail\" OR subject:\"a b\"", line(Words, "in:\"Work/Old mail\"", "subject:\"a b\""))
        same("is:unread http://example.com 10:30", line(Words, "is:unread"), line(Words, "http://example.com"), line(Words, "10:30"))
        same("category:promotions list:news", line(Words, "category:promotions"), line(Words, "list:news"))
    }

    @Test fun wordsInQuotesThatWouldReadAsSomethingElseStayInQuotes() {
        same("\"-5\" \"OR\" \"from:ana\"", line(Words, "\"-5\""), line(Words, "\"OR\""), line(Words, "\"from:ana\""))
        same("from:\"-x\" subject:re:x subject:\"to:x\"", line(From, "-x"), line(Subject, "re:x"), line(Subject, "to:x"))
        same("\"from:ana lee\" x", line(Words, "\"from:ana lee\""), line(Words, "x"))
        same("-\"from:ana\"", without(Words, "\"from:ana\""))
    }

    @Test fun oddSpellingsKeepTheirMeaning() {
        // Each with the same meaning, written the one way.
        for ((query, written) in listOf(
            "  FROM:Ana   from:\"bo\" " to "from:Ana from:bo",
            "a AND b" to "a b",
            "OR a OR OR b OR" to "a OR b",
            "from: a" to "a",
            "a OR from: b" to "a OR b",
            "\"\" a" to "a",
            "-a b -\"c\"" to "b -a -c",
            "has:attachments has:attachment" to "has:attachment",
            "from:a OR from:a" to "from:a",
            "from:\"never closed" to "from:\"never closed\"",
            "\"a\"b" to "a b",
            "from:\" a\"" to "from:\" a\"",
            "ab\"c d" to "ab\"c d",
            "- a" to "\"-\" a",
            "--a" to "-\"-a\"",
        )) {
            assertEquals(query, written, FilterSearch.write(FilterSearch.read(query)))
            assertEquals(query, FilterSearch.read(query), FilterSearch.read(written))
        }
        assertTrue(FilterSearch.read("").isEmpty())
    }

    @Test fun oneOrOfSeveralKindsIsAnyOfThem() {
        for ((query, lines) in listOf(
            "from:a OR subject:b" to listOf(line(From, "a"), line(Subject, "b")),
            "from:a OR subject:b OR from:c -from:d -e" to listOf(line(From, "a", "c"), line(Subject, "b"), without(From, "d"), without(Words, "e")),
            "from:a OR invoice OR \"your order\" OR has:attachment" to listOf(line(From, "a"), line(Words, "invoice", "your order"), line(Attachment)),
            "to:a OR subject:b OR cc:a" to listOf(line(Recipient, "a"), line(Subject, "b")),
        )) {
            val ask = FilterSearch.ask(search(query))
            assertEquals(query, FilterAsk(lines, any = true), ask)
            val written = FilterSearch.match(ask)
            assertNull(query, written.rule)
            assertEquals(query, ask, FilterSearch.ask(search(written.query)))
        }
        // One kind, or something only a search says among them, is no choice of lines.
        for (query in listOf("from:a OR from:b", "a OR b", "from:a OR in:work", "from:a OR -b", "to:a OR cc:a")) {
            assertFalse(query, FilterSearch.ask(search(query)).any)
        }
    }

    @Test fun whatNoSearchSaysIsARule() {
        fun rules(ask: FilterAsk, rule: MailRule) {
            val match = FilterSearch.match(ask)
            assertEquals(FilterMatch("", rule), match)
            assertEquals(ask, FilterSearch.ask(MailFilter("", "", rule)))
        }
        val order = FilterLine(Subject, listOf("order #\\d{2,3}"), RuleHow.PATTERN)
        rules(FilterAsk(listOf(order)), rule(wanted = arrayOf(condition(RuleField.SUBJECT, RuleHow.PATTERN, "order #\\d{2,3}"))))
        rules(
            FilterAsk(listOf(FilterLine(From, listOf("shop.example"), RuleHow.AT), order, line(Words, "two words"), line(Attachment), without(From, "ana")), any = true),
            rule(
                any = true, unless = listOf(condition(RuleField.FROM, RuleHow.HAS, "ana")),
                condition(RuleField.FROM, RuleHow.AT, "shop.example"), condition(RuleField.SUBJECT, RuleHow.PATTERN, "order #\\d{2,3}"),
                condition(RuleField.WORDS, RuleHow.HAS, "\"two words\""), condition(RuleField.ATTACHMENT, RuleHow.HAS),
            ),
        )
        rules(FilterAsk(listOf(line(Body, "invoice"), line(Text, "due"))), rule(wanted = arrayOf(condition(RuleField.BODY, RuleHow.HAS, "invoice"), condition(RuleField.TEXT, RuleHow.HAS, "due"))))
        // Longer than a search may be, it can still be a rule.
        val long = line(Subject, "a".repeat(300), "b".repeat(300))
        rules(FilterAsk(listOf(long)), rule(wanted = arrayOf(condition(RuleField.SUBJECT, RuleHow.HAS, "a".repeat(300), "b".repeat(300)))))
        // Nothing asked is neither.
        assertTrue(FilterSearch.match(FilterAsk(listOf(line(From), without(Words)))).isEmpty)
    }

    @Test fun whatMailMustNotHaveIsARuleAndReadsBackTheSame() {
        for (field in FilterField.entries) for (how in field.hows.filter { it.isNot }) {
            val line = FilterLine(field, if (field == Attachment) emptyList() else listOf("tea", "milk"), how)
            val match = FilterSearch.match(FilterAsk(listOf(line(From, "ana"), line)))
            assertEquals("$field $how", rule(wanted = arrayOf(condition(RuleField.FROM, RuleHow.HAS, "ana"), RuleCondition(field.rule, how, line.values))), match.rule)
            assertEquals(listOf(line(From, "ana"), line), FilterSearch.ask(MailFilter("", "", match.rule)).lines)
        }
        // Two things it must not have at once stay one line: apart, either would be enough.
        val both = condition(RuleField.WORDS, RuleHow.HAS_NOT, "red blue")
        assertEquals(listOf(FilterLine(Words, listOf("red AND blue"), RuleHow.HAS_NOT)), FilterSearch.ask(MailFilter("", "", rule(wanted = arrayOf(both)))).lines)
        // Each way has its opposite right after it, and a pattern is one whichever way around.
        for (how in RuleHow.entries) {
            assertEquals(how, how.opposite.opposite)
            assertEquals(how.plain, how.opposite.plain)
            assertTrue(how.isNot != how.opposite.isNot)
        }
        assertEquals(listOf(RuleHow.HAS, RuleHow.HAS_NOT, RuleHow.PATTERN, RuleHow.PATTERN_NOT), Body.hows)
        assertEquals(listOf("a, b OR c"), FilterSearch.values(Subject, "a, b OR c", RuleHow.PATTERN_NOT))
        assertFalse(FilterSearch.endsValue("a,", RuleHow.PATTERN_NOT))
    }

    @Test fun aRulesWordsAreReadAsTheEngineMeansThem() {
        fun lines(rule: MailRule) = FilterSearch.ask(MailFilter("", "", rule)).lines
        val pattern = condition(RuleField.BODY, RuleHow.PATTERN, "x+")
        // Side by side they are lines of their own; where they must stay one, all of them, not a phrase.
        assertEquals(
            listOf(line(Words, "red"), line(Words, "blue", "green"), FilterLine(Body, listOf("x+"), RuleHow.PATTERN)),
            lines(rule(wanted = arrayOf(condition(RuleField.WORDS, RuleHow.HAS, "red blue OR green"), pattern))),
        )
        val kept = rule(any = true, unless = listOf(condition(RuleField.WORDS, RuleHow.HAS, "late is:unread")), condition(RuleField.WORDS, RuleHow.HAS, "red blue", "green"), pattern)
        assertEquals(
            listOf(line(Words, "red AND blue", "green"), FilterLine(Body, listOf("x+"), RuleHow.PATTERN), without(Words, "late is:unread")), lines(kept),
        )
        assertEquals("red AND blue", FilterSearch.match(FilterSearch.ask(MailFilter("", "", kept))).rule!!.`when`[0].values[0])
    }

    @Test fun aPatternIsOneValueAsItIs() {
        assertEquals(listOf("a{2,3} OR \"b\""), FilterSearch.values(Subject, " a{2,3} OR \"b\" ", RuleHow.PATTERN))
        assertFalse(FilterSearch.endsValue("a{2,", RuleHow.PATTERN))
        assertTrue(FilterSearch.endsValue("a,"))
        assertTrue(FilterSearch.values(Subject, "  ", RuleHow.PATTERN).isEmpty())
    }

    @Test fun aDateInWordsIsOneValue() {
        assertEquals(listOf(line(Words, "since:\"15 March 2026\""), line(Words, "x")), FilterSearch.read("since:15 March 2026 x"))
        assertEquals(listOf(line(Words, "after:\"Mar 2026\"")), FilterSearch.read("after:Mar 2026"))
        same("after:2026 march", line(Words, "after:2026"), line(Words, "march"))
    }

    @Test fun whatIsTypedBecomesValues() {
        assertEquals(listOf("a@example.com", "b"), FilterSearch.values(From, " a@example.com ,b, ,b"))
        assertEquals(listOf("invoice", "order 2041"), FilterSearch.values(Subject, "invoice OR \"order  2041\""))
        assertEquals(listOf("one, two", "three"), FilterSearch.values(Words, "\"one, two\", three"))
        assertEquals(listOf("\"-5\""), FilterSearch.values(Words, "\"-5\""))
        // A quote never closed is left out, and does not hide the comma.
        assertEquals(listOf("5 inch", "b"), FilterSearch.values(Subject, "5\" inch, b"))
        assertEquals(listOf("ORder"), FilterSearch.values(Subject, "ORder"))
        assertEquals(listOf("newer_than:7d", "-from:ana"), FilterSearch.values(Words, "newer_than:7d, -from:ana"))
        assertEquals(listOf("@example.com"), FilterSearch.values(From, "@example.com"))
        // Several words are one value only where a name or a subject goes.
        for (key in listOf("from", "to", "cc", "bcc", "subject")) assertEquals(listOf("$key:\"Mira Lee\""), FilterSearch.values(Words, "$key:Mira Lee"))
        assertEquals(listOf("is:unread invoice"), FilterSearch.values(Words, "is:unread invoice"))
        same("is:unread invoice", line(Words, "is:unread"), line(Words, "invoice"))
        assertEquals("is:unread invoice", FilterSearch.write(listOf(line(Words, "is:unread invoice"))))
        assertTrue(FilterSearch.values(Words, " , \"\" ").isEmpty())
    }

    @Test fun whatIsTypedIsQuotedWhenItMustBe() {
        assertEquals("subject:\"to:do\" subject:re:do subject:\"-5\" \"two words\"", FilterSearch.write(listOf(
            line(Subject, "to:do"), line(Subject, "re:do"), line(Subject, "-5"), line(Words, "two words"), line(From), without(Words),
        )))
    }

    @Test fun theLengthIsTheEnginesInBytes() {
        assertFalse(FilterSearch.isTooLong("a".repeat(500)))
        assertTrue(FilterSearch.isTooLong("é".repeat(251)))
    }

    // A subject's words

    private fun SubjectWords.after(vararg taps: Int): String? =
        taps.fold(null as IntRange?) { picked, word -> tapped(word, picked) }?.let(::phrase)

    @Test fun wordsTappedStaySideBySide() {
        val subject = SubjectWords("Re: Fwd: Q4 launch plan, final review!")
        assertEquals(listOf("Q4", "launch", "plan,", "final", "review!"), subject.words)
        assertEquals("plan", subject.after(2))
        assertEquals("plan, final", subject.after(2, 3))
        assertEquals("Q4 launch plan, final", subject.after(3, 0))
        assertEquals("launch plan, final review", subject.after(0, 4, 0))
        assertEquals("Q4 launch plan, final", subject.after(0, 4, 4))
        assertEquals("plan", subject.after(0, 4, 2))
        assertNull(subject.after(1, 1))
    }

    @Test fun thePhraseTakenIsFoundBackInTheSubject() {
        val subject = SubjectWords("Your parcel: your parcel (2)")
        assertEquals(1..1, subject.picked(listOf("other", "PARCEL")))
        // The same word twice: the one that was tapped.
        assertEquals(3..3, subject.picked(listOf("parcel"), last = 3..3))
        assertEquals(0..1, subject.picked(listOf("your parcel")))
        assertNull(subject.picked(listOf("your letter")))
        assertNull(subject.picked(listOf("your letter"), last = 9..9))
    }

    @Test fun quotesInASubjectAreNeverInAPhrase() {
        val subject = SubjectWords("The \"big one\" is here")
        assertEquals(listOf("The", "big", "one", "is", "here"), subject.words)
        assertEquals("big one", subject.after(1, 2))
        assertEquals("is", subject.after(1, 3))
    }

    @Test fun aSubjectWithoutSpacesIsSplitInWords() {
        val subject = SubjectWords("Re: 請求書のお知らせ 2041")
        assertTrue(subject.words.toString(), subject.words.size > 2)
        assertEquals("請求書のお知らせ 2041", subject.phrase(subject.words.indices))
        val two = subject.tapped(1, 0..0)!!
        assertTrue("請求書のお知らせ".startsWith(subject.phrase(two)))
    }

    @Test fun aSubjectWithNothingToTapHasNoWords() {
        assertTrue(SubjectWords("").words.isEmpty())
        assertTrue(SubjectWords("Re: ...").words.isEmpty())
    }
}
