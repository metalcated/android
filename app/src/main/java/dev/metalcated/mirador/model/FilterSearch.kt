package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.MailFilter
import dev.metalcated.mirador.core.MailRule
import dev.metalcated.mirador.core.RuleCondition
import dev.metalcated.mirador.core.RuleField
import dev.metalcated.mirador.core.RuleHow
import java.text.BreakIterator

/** What a line of a filter looks at: [key] is its search word, where there is one; [rule] what the engine's rules call it. */
enum class FilterField(val key: String?, val rule: RuleField) {
    From("from", RuleField.FROM), To("to", RuleField.TO), Cc("cc", RuleField.CC), Recipient(null, RuleField.RECIPIENT),
    Subject("subject", RuleField.SUBJECT), Body(null, RuleField.BODY), Text(null, RuleField.TEXT), File("filename", RuleField.FILE),
    Attachment(null, RuleField.ATTACHMENT),

    /** Anywhere in the mail, and whatever fits no other field (`newer_than:7d`, `from:a OR subject:b` beside more), as typed. */
    Words(null, RuleField.WORDS);

    /** It is about people. */
    val isPeople: Boolean get() = this == From || this == To || this == Cc || this == Recipient

    /** Its name says how it is compared ("Has an attachment", "Has no attachment"). */
    val saysHow: Boolean get() = this == Attachment || this == Words

    /** The ways it is compared, the usual one first and each before its opposite, as the engine's `rule_hows` has them. */
    val hows: List<RuleHow>
        get() {
            val plain = RuleHow.entries.filterNot { it.isNot }
            return when (this) {
                From, To, Cc, Recipient -> plain
                Subject, File -> plain - RuleHow.AT
                Body, Text -> listOf(RuleHow.HAS, RuleHow.PATTERN)
                Attachment, Words -> listOf(RuleHow.HAS)
            }.flatMap { listOf(it, it.opposite) }
        }
}

/** The other way around: "doesn't contain" for "contains", and back. */
val RuleHow.opposite: RuleHow
    get() = when (this) {
        RuleHow.HAS -> RuleHow.HAS_NOT
        RuleHow.IS -> RuleHow.IS_NOT
        RuleHow.AT -> RuleHow.AT_NOT
        RuleHow.STARTS -> RuleHow.STARTS_NOT
        RuleHow.ENDS -> RuleHow.ENDS_NOT
        RuleHow.PATTERN -> RuleHow.PATTERN_NOT
        RuleHow.HAS_NOT -> RuleHow.HAS
        RuleHow.IS_NOT -> RuleHow.IS
        RuleHow.AT_NOT -> RuleHow.AT
        RuleHow.STARTS_NOT -> RuleHow.STARTS
        RuleHow.ENDS_NOT -> RuleHow.ENDS
        RuleHow.PATTERN_NOT -> RuleHow.PATTERN
    }

/** It asks for what mail must not have. */
val RuleHow.isNot: Boolean
    get() = when (this) {
        RuleHow.HAS, RuleHow.IS, RuleHow.AT, RuleHow.STARTS, RuleHow.ENDS, RuleHow.PATTERN -> false
        RuleHow.HAS_NOT, RuleHow.IS_NOT, RuleHow.AT_NOT, RuleHow.STARTS_NOT, RuleHow.ENDS_NOT, RuleHow.PATTERN_NOT -> true
    }

/** How it compares, whichever way around. */
val RuleHow.plain: RuleHow get() = if (isNot) opposite else this

/**
 * One line of a filter: any of [values], compared as [how] says, is enough, or for one that says
 * not ([isNot]), none may be there; an exception ([isException]) leaves alone what matches it.
 */
data class FilterLine(
    val field: FilterField, val values: List<String> = emptyList(), val how: RuleHow = RuleHow.HAS, val isException: Boolean = false,
) {
    /** Nothing asked yet: it is left out. */
    val isEmpty: Boolean get() = this.field != FilterField.Attachment && values.isEmpty()

    /** A search has a word for it; else only a rule does. What mail must not have is a rule too: a search would bring it back as an exception. */
    val isSearch: Boolean get() = how == RuleHow.HAS && this.field != FilterField.Body && this.field != FilterField.Text
}

/** All a filter asks of mail: its [lines], every one of which must match, or with [any], one; and none of its exceptions. */
data class FilterAsk(val lines: List<FilterLine>, val any: Boolean = false)

/** What a filter matches, as the engine keeps it: a search, or where no search says it, a rule. */
data class FilterMatch(val query: String, val rule: MailRule? = null) {
    val isEmpty: Boolean get() = query.isBlank() && rule == null
}

/**
 * A filter's search as lines, and back (iOS: FilterSearch). The engine reads a search as groups
 * that must all match, each of terms joined by OR (`query.rs`); here a group is a line, and a
 * group that fits no field is a line of [FilterField.Words] that writes back the same text, so
 * nothing of a filter made elsewhere is lost. What no search says (a pattern, words in the text
 * alone) is written as one of the engine's rules (`rules.rs`), which reads searches the same way.
 */
object FilterSearch {
    /** The longest search the engine takes, in UTF-8 bytes. */
    private const val MAX_BYTES = 500

    /** Longer than the engine takes. */
    fun isTooLong(query: String): Boolean = query.encodeToByteArray().size > MAX_BYTES

    // Writing

    /** What [ask] is for the engine: a search where one says it and is short enough, else a rule. */
    fun match(ask: FilterAsk): FilterMatch {
        val lines = ask.lines.filterNot { it.isEmpty }
        if (lines.isEmpty()) return FilterMatch("")
        write(lines, ask.any)?.takeUnless(::isTooLong)?.let { return FilterMatch(it) }
        fun conditions(isException: Boolean) = lines.filter { it.isException == isException }.map { line ->
            RuleCondition(line.field.rule, line.how, if (line.field == FilterField.Words) line.values.map(::words) else line.values)
        }
        return FilterMatch("", MailRule(any = ask.any, `when` = conditions(false), unless = conditions(true)))
    }

    /**
     * The search [lines] ask for, side by side as all of them must match, or with [any] joined by
     * OR; then what is left out. Null when no search says it.
     */
    fun write(lines: List<FilterLine>, any: Boolean = false): String? {
        val asked = lines.filterNot { it.isEmpty }
        if (!asked.all { it.isSearch }) return null
        val (without, wanted) = asked.partition { it.isException }
        val isAny = any && wanted.size > 1
        val groups = wanted.map { line -> (if (isAny) singles(line) else terms(line)) ?: return null }
        val left = without.flatMap { singles(it) ?: return null }.map { "-$it" }
        val search = if (isAny) listOf(groups.flatten().joinToString(" OR ")) else groups.map { it.joinToString(" OR ") }
        return (search + left).joinToString(" ")
    }

    /** The values of [line] as search terms, any one of which is enough; null when they are not. */
    private fun terms(line: FilterLine): List<String>? = when (line.field) {
        FilterField.Attachment -> listOf("has:attachment")
        // Several things at once are not one of several.
        FilterField.Words -> line.values.map(::words).takeIf { it.size == 1 || it.all { text -> groups(tokens(text)).size == 1 } }
        FilterField.Recipient -> line.values.flatMap { listOf("to:${quoted(it)}", "cc:${quoted(it)}") }
        else -> line.values.map { "${line.field.key}:${quoted(it)}" }
    }

    /** [terms], each of them one term that can stand in an OR with others or be left out. */
    private fun singles(line: FilterLine): List<String>? {
        if (line.field != FilterField.Words) return terms(line)
        return line.values.flatMap { value ->
            val group = groups(tokens(words(value))).singleOrNull()?.takeIf { group -> group.none { it.not } } ?: return null
            group.map { if (it.isSyntax || it.hasQuote) it.raw else quoted(it.value) }
        }
    }

    /**
     * What was typed or pasted in [field], as values: split at commas and OR, trimmed, each once.
     * A pattern is one, as it is.
     */
    fun values(field: FilterField, typed: String, how: RuleHow = RuleHow.HAS): List<String> {
        if (how.plain == RuleHow.PATTERN) return listOf(typed.trim()).filter { it.isNotEmpty() }
        return split(typed).map { if (field == FilterField.Words) asWords(it) else plain(it) }.filter { it.isNotEmpty() }.distinct()
    }

    /** A comma or OR after a value being typed: it is one now. Not inside quotes still open, nor in a pattern. */
    fun endsValue(typed: String, how: RuleHow = RuleHow.HAS): Boolean =
        how.plain != RuleHow.PATTERN && typed.count { it == '"' } % 2 == 0 && split(typed).size > 1

    /** Bare when it can be, in quotes when it has spaces or would read as something else. */
    private fun quoted(value: String): String {
        val bare = value.none { it.isWhitespace() || it == '"' } && !value.startsWith("-") && value != "OR" && value != "AND" &&
            !(value.contains(':') && value.substringBefore(':').lowercase() in keys)
        return if (bare) value else "\"${value.replace("\"", "")}\""
    }

    /** A value of Has the words: what [asWords] kept as search words goes as it is, the rest is a word or a phrase. */
    private fun words(value: String): String = if (tokens(value).any { it.isSyntax || it.hasQuote }) value else quoted(value)

    /**
     * What was typed in Has the words: words are one phrase, their quotes out; search words
     * (`newer_than:7d`, `-from:ana`) stay as typed, a name or a subject after its key in quotes.
     */
    private fun asWords(typed: String): String {
        val text = collapsed(typed)
        val tokens = tokens(text)
        if (tokens.none { it.isSyntax }) return plain(text)
        val first = tokens.first()
        val isName = first.key in named && !first.isQuoted && tokens.size > 1 && tokens.drop(1).none { it.isSyntax || it.isQuoted }
        if (!isName) return text
        val sign = if (first.not) "-" else ""
        return "$sign${first.key}:\"${plain(text.removePrefix("-").substringAfter(':'))}\""
    }

    private fun plain(text: String): String = collapsed(text.replace("\"", ""))

    private fun collapsed(text: String): String = text.trim().split(spaces).joinToString(" ")

    /** Splits at commas and at OR between spaces, outside quotes that close. */
    private fun split(typed: String): List<String> {
        val parts = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < typed.length) {
            if (typed[i] == '"') {
                val end = typed.indexOf('"', i + 1)
                if (end > 0) i = end
            } else if (typed[i] in ",，、") {
                parts += typed.substring(start, i)
                start = i + 1
            } else if (typed[i].isWhitespace()) {
                or.matchAt(typed, i)?.let {
                    parts += typed.substring(start, i)
                    start = it.range.last + 1
                    i = it.range.last
                }
            }
            i++
        }
        return parts + typed.substring(start)
    }

    // Reading

    /** What [filter] asks for, whichever way it is kept. */
    fun ask(filter: MailFilter): FilterAsk = filter.rule?.let(::ask) ?: ask(filter.query)

    /** [query] as lines, one for each group; or one for each kind in its only group, any of them enough. What is left out comes last. */
    fun ask(query: String): FilterAsk {
        val (without, wanted) = groups(tokens(collapsed(query))).partition { it.singleOrNull()?.not == true }
        val kinds = wanted.singleOrNull()?.let(::kinds).orEmpty()
        // Asked twice is asked once.
        val lines = if (kinds.size > 1) kinds else wanted.map(::line).let { all -> all.filterIndexed { i, line -> line.field != FilterField.Attachment || all.indexOf(line) == i } }
        return FilterAsk(lines + gathered(without.map { kind(it.single()) ?: FilterLine(FilterField.Words, listOf(it.single().alone)) }).map { it.copy(isException = true) }, any = kinds.size > 1)
    }

    /** The lines of [query]. */
    fun read(query: String): List<FilterLine> = ask(query).lines

    private fun ask(rule: MailRule): FilterAsk {
        val any = rule.any && rule.`when`.size > 1
        return FilterAsk(rule.`when`.flatMap { lines(it, isAlone = any) } + rule.unless.flatMap { lines(it, isAlone = true) }.map { it.copy(isException = true) }, any)
    }

    /** A rule's [condition] as a line. Its words are a search: several of them, side by side, are lines of their own, unless it must stay one ([isAlone], or mail must not have them). */
    private fun lines(condition: RuleCondition, isAlone: Boolean): List<FilterLine> {
        val field = FilterField.entries.first { it.rule == condition.field }
        if (field != FilterField.Words) return listOf(FilterLine(field, condition.values, condition.how))
        val searches = condition.values.map { groups(tokens(collapsed(it))) }
        if (!isAlone && condition.how == RuleHow.HAS && searches.size == 1) return searches.single().map(::line)
        val values = searches.flatMapIndexed { index, groups ->
            val group = groups.singleOrNull()
            when {
                group != null -> group.map { it.asWords }
                groups.flatten().any { it.isSyntax } -> listOf(collapsed(condition.values[index]))
                // Plain words side by side are all of them, not a phrase.
                else -> listOf(groups.flatten().joinToString(" AND ") { it.raw })
            }
        }
        return listOf(FilterLine(field, values.distinct(), condition.how))
    }

    private fun line(group: List<Token>): FilterLine =
        kinds(group)?.singleOrNull()?.takeIf { it.field != FilterField.Words } ?: FilterLine(FilterField.Words, group.map { it.asWords }.distinct())

    /** The terms of an OR as lines, one for each kind; null when one of them is of none. */
    private fun kinds(group: List<Token>): List<FilterLine>? {
        val lines = gathered(group.map { term -> kind(term).takeUnless { term.not } ?: return null })
        // To or Cc, of the same people.
        val to = lines.firstOrNull { it.field == FilterField.To }
        val cc = lines.firstOrNull { it.field == FilterField.Cc }
        if (to == null || to.values != cc?.values) return lines
        return lines.filterNot { it === cc }.map { if (it === to) it.copy(field = FilterField.Recipient) else it }
    }

    /** One term as a line, whether or not it is left out; null for what only the search says (a date, `in:`). */
    private fun kind(term: Token): FilterLine? {
        if (term.key == null) return FilterLine(FilterField.Words, listOf(term.alone))
        if (term.key == "has" && term.value.lowercase() in attachments) return FilterLine(FilterField.Attachment)
        val field = FilterField.entries.firstOrNull { it.key == term.key } ?: return null
        return if (term.isPlain) FilterLine(field, listOf(term.value)) else null
    }

    /** The lines of one field as one, where the first is. */
    private fun gathered(lines: List<FilterLine>): List<FilterLine> =
        lines.groupBy { it.field }.map { (field, same) -> FilterLine(field, same.flatMap { it.values }.distinct()) }

    /** The terms joined by OR, together; as the engine does, one with nothing to look for is no term. */
    private fun groups(tokens: List<Token>): List<List<Token>> {
        val groups = mutableListOf<MutableList<Token>>()
        var or = false
        for (token in joinedDates(tokens)) {
            if (token.isOr) {
                or = groups.isNotEmpty()
                continue
            }
            if (token.isAnd || token.value.isBlank()) continue
            if (or) groups.last() += token else groups += mutableListOf(token)
            or = false
        }
        return groups
    }

    /** "since:15 March 2026" is one date, as the engine reads it: written in quotes from here on. */
    private fun joinedDates(tokens: List<Token>): List<Token> {
        val joined = mutableListOf<Token>()
        var i = 0
        while (i < tokens.size) {
            val token = tokens[i++]
            var date = token
            if (token.key in dates && !token.isQuoted && !token.value.matches(year)) {
                val next = tokens.drop(i).take(2).takeWhile { !it.isSyntax && !it.isQuoted }
                for (n in 1..next.size) {
                    val value = (listOf(token) + next.take(n)).joinToString(" ") { it.value }
                    if (!isSpelledDate(value)) continue
                    date = token.copy(value = value, isQuoted = true, raw = "${token.key}:\"$value\"")
                    i += n
                    break
                }
            }
            joined += date
        }
        return joined
    }

    /** A year and a month by its English name, with a day or not. In another language the words stay apart, and are written back as they were. */
    private fun isSpelledDate(value: String): Boolean {
        val parts = value.lowercase().split(' ', ',', '.').filter { it.isNotEmpty() }
        val (numbers, names) = parts.partition { part -> part.all { it.isDigit() } }
        return names.size == 1 && names[0].length >= 3 && months.any { it.startsWith(names[0]) } &&
            numbers.count { it.length == 4 } == 1 && numbers.all { it.length == 4 || it.length <= 2 } && numbers.size <= 2
    }

    /** One piece of a search, read as the engine's `tokens` does. */
    private data class Token(val not: Boolean, val key: String?, val value: String, val isQuoted: Boolean, val raw: String) {
        val isOr get() = isBare && value == "OR"
        val isAnd get() = isBare && value == "AND"
        private val isBare get() = !not && key == null && !isQuoted

        /** More than a word: the language does something with it. */
        val isSyntax: Boolean get() = not || key != null || isOr || isAnd || (isQuoted && tokens(value).any { it.isSyntax })

        /** A quote in the middle of a word (`5"x`). */
        val hasQuote get() = !isQuoted && value.contains('"')

        /** A value that is the same once cleaned: a field can hold it. */
        val isPlain get() = value.isNotEmpty() && plain(value) == value

        /** As Has the words holds it, writing back the same. */
        val asWords: String
            get() = if (!isSyntax && isPlain) value else (if (not) "-" else "") + raw

        /** [asWords], without the "-" before it. */
        val alone: String
            get() = if (key == null && !isQuoted && value.startsWith("-")) "\"$value\"" else copy(not = false).asWords
    }

    private fun tokens(text: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        while (i < text.length) {
            if (text[i].isWhitespace()) {
                i++
                continue
            }
            val not = text[i] == '-' && i + 1 < text.length && !text[i + 1].isWhitespace()
            if (not) i++
            val start = i
            var key: String? = null
            var quote = if (text[i] == '"') i else -1
            while (quote < 0 && i < text.length && !text[i].isWhitespace()) {
                if (text[i] == ':' && key == null) {
                    key = text.substring(start, i).lowercase().takeIf { it in keys }
                    if (key != null && text.getOrNull(i + 1) == '"') quote = i + 1
                }
                i++
            }
            if (quote >= 0) {
                val end = text.indexOf('"', quote + 1).let { if (it < 0) text.length else it }
                i = minOf(end + 1, text.length)
                // One left open is closed: it ends there anyway, and more can come after it.
                tokens += Token(not, key, text.substring(quote + 1, end), true, text.substring(start, end) + "\"")
            } else {
                val raw = text.substring(start, i)
                tokens += Token(not, key, if (key != null) raw.substringAfter(':') else raw, false, raw)
            }
        }
        return tokens
    }

    private val spaces = Regex("\\s+")
    private val or = Regex("\\s+OR(?=\\s)")
    private val attachments = setOf("attachment", "attachments")

    /** The search words whose value can be several words: people and subjects. */
    private val named = setOf("from", "to", "cc", "bcc", "subject")
    private val dates = setOf("before", "after", "since")
    private val year = Regex("\\d{4}")
    private val months = listOf(
        "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december",
    )

    /** The engine's search words, and those only Gmail has. */
    private val keys = setOf(
        "from", "to", "cc", "bcc", "with", "subject", "in", "label", "is", "has", "filename", "before", "after", "since",
        "older_than", "newer_than", "older", "newer",
        "category", "larger", "smaller", "size", "deliveredto", "list", "rfc822msgid", "around",
    )
}

/**
 * A subject's words, to tap in a filter made from its mail. Those picked are side by side and
 * make one phrase, taken from the subject as it is written: its punctuation inside, none at the
 * ends. A language written without spaces is split by the system's own word breaker.
 */
class SubjectWords(subject: String) {
    private val text = RelatedMail.topic(subject).trim().split(Regex("\\s+")).joinToString(" ")
    private val places: List<IntRange> = chunks(text)

    /** The words, as the subject writes them. */
    val words: List<String> = places.map { text.substring(it) }

    /** The words [picked], as the filter looks for them. */
    fun phrase(picked: IntRange): String =
        text.substring(places[picked.first].first, places[picked.last].last + 1).trim { !it.isLetterOrDigit() && !isMark(it) }

    /** The words one of [values] stands for: those at [last], when they are still the ones (a word can be there twice), else the first. */
    fun picked(values: List<String>, last: IntRange? = null): IntRange? {
        fun isOne(range: IntRange) = values.any { it.equals(phrase(range), ignoreCase = true) }
        if (last != null && last.last < words.size && isOne(last)) return last
        for (first in words.indices) for (end in first until words.size) if (isOne(first..end)) return first..end
        return null
    }

    /**
     * What is picked after a tap on [word]: it alone, or with those [picked] and all between; an
     * end lets go, and inside only it stays.
     */
    fun tapped(word: Int, picked: IntRange?): IntRange? {
        val next = when {
            picked == null -> word..word
            word < picked.first -> word..picked.last
            word > picked.last -> picked.first..word
            picked.first == picked.last -> return null
            word == picked.first -> word + 1..picked.last
            word == picked.last -> picked.first until word
            else -> word..word
        }
        // A phrase cannot have a quote in it: the word alone.
        return if (phrase(next).contains('"')) word..word else next
    }

    companion object {
        private val unspaced = setOf(
            Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.THAI,
            Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR,
        )

        /** An accent or a vowel sign written after its letter is part of it. */
        private fun isMark(char: Char): Boolean = when (Character.getType(char)) {
            Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt() -> true
            else -> false
        }

        /** Where each word is: between spaces or quotes, with a letter or a digit in it. */
        private fun chunks(text: String): List<IntRange> = Regex("[^\\s\"]+").findAll(text).flatMap { match ->
            if (match.value.codePoints().noneMatch { Character.UnicodeScript.of(it) in unspaced }) return@flatMap listOf(match.range)
            val breaks = BreakIterator.getWordInstance().apply { setText(match.value) }
            generateSequence(breaks.first() to breaks.next()) { (_, end) -> end to breaks.next() }
                .takeWhile { (_, end) -> end != BreakIterator.DONE }
                .map { (start, end) -> match.range.first + start until match.range.first + end }
                .toList()
        }.filter { range -> text.substring(range).codePoints().anyMatch(Character::isLetterOrDigit) }.toList()
    }
}
