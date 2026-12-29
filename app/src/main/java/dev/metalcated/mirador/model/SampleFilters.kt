package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.FilterProblem
import dev.metalcated.mirador.core.MailFilter
import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.core.Person
import dev.metalcated.mirador.core.RuleCondition
import dev.metalcated.mirador.core.RuleField
import dev.metalcated.mirador.core.RuleHow
import dev.metalcated.mirador.core.RuleOffer
import dev.metalcated.mirador.core.SuggestedCondition
import java.util.regex.PatternSyntaxException

/**
 * The demo's mail filters, kept in memory as the engine's `filters.rs` keeps them, and a small
 * reading of their search on the sample mail. No new mail comes in the demo: a filter acts on
 * what is there when it is asked to.
 */
internal class SampleFilters(accounts: Collection<String>) {
    private val kept = mutableMapOf<String, List<MailFilter>>()
    private var made = 0

    init {
        val work = SampleData.work.id
        val personal = SampleData.personal.id
        if (work in accounts) {
            save(work, filter("from:${SampleData.linear.address}").copy(archive = true, markRead = true))
            save(work, filter("subject:invoice has:attachment").copy(star = true, labelIds = listOf(SampleData.labelId("Finance"))))
        }
        if (personal in accounts) save(personal, filter("from:flytap.com").copy(moveTo = SampleData.labelId("Travel")))
    }

    private fun filter(query: String) = MailFilter("", query, archive = false, markRead = false, star = false, labelIds = emptyList(), moveTo = null, trash = false, madeMs = 0)

    fun list(accountId: String): List<MailFilter> = kept[accountId].orEmpty()

    fun problem(accountId: String, filter: MailFilter): FilterProblem? {
        val lines = FilterSearch.ask(filter).lines
        val words = lines.filter { it.field == FilterField.Words }
        val unread = lines.filter { it.how.plain == RuleHow.PATTERN }.flatMap { it.values }.firstOrNull { pattern(it) == null }
        val acts = filter.archive || filter.markRead || filter.star || filter.trash || filter.moveTo != null || filter.labelIds.isNotEmpty()
        return when {
            lines.isEmpty() || FilterSearch.isTooLong(filter.query) -> FilterProblem.NotASearch
            unread != null -> FilterProblem.BadPattern(unread, "it is not closed")
            words.any { line -> line.values.any { it.removePrefix("-").substringBefore(':').lowercase() in gmailOnly } } -> FilterProblem.OnlyGmailKnows
            // Words left out, dates and flags alone tell no new mail from the rest.
            lines.all { line -> line.isException || (line.field == FilterField.Words && !line.how.isNot && line.values.any(::isWeak)) } ->
                FilterProblem.MatchesEverything
            !acts -> FilterProblem.NoAction
            list(accountId).size >= MOST && list(accountId).none { it.id == filter.id } -> FilterProblem.TooMany
            else -> null
        }
    }

    fun save(accountId: String, filter: MailFilter): MailFilter {
        if (problem(accountId, filter) != null) throw MiradorException.Invalid("Choose something for the filter to do.")
        val list = list(accountId)
        val folder = filter.moveTo.takeUnless { filter.trash }
        val saved = filter.copy(
            id = filter.id.ifEmpty { "sample-filter-${++made}" },
            query = filter.query.trim().split(Regex("\\s+")).joinToString(" "),
            archive = filter.archive && !filter.trash && folder == null, moveTo = folder,
        )
        kept[accountId] = if (list.any { it.id == saved.id }) list.map { if (it.id == saved.id) saved else it } else list + saved
        return saved
    }

    /** The places filters name follow a rename ([ids], each old id's new one), as the engine's do. */
    fun follow(accountId: String, ids: Map<String, String>) {
        kept[accountId] = list(accountId).map { filter ->
            filter.copy(labelIds = filter.labelIds.map { ids[it] ?: it }, moveTo = filter.moveTo?.let { ids[it] ?: it })
        }
    }

    fun delete(accountId: String, id: String) {
        kept[accountId] = list(accountId).filter { it.id != id }
    }

    fun move(accountId: String, id: String, to: Int) {
        val list = list(accountId).toMutableList()
        val at = list.indexOfFirst { it.id == id }
        if (at < 0) return
        val filter = list.removeAt(at)
        list.add(minOf(to, list.size), filter)
        kept[accountId] = list
    }

    companion object {
        private const val MOST = 200
        private val gmailOnly = setOf("category", "larger", "smaller", "size", "deliveredto", "list", "rfc822msgid", "around")
        private val weak = setOf("is", "before", "after", "since", "older_than", "newer_than", "older", "newer")

        private fun isWeak(value: String) = value.startsWith("-") || value.substringBefore(':', "").lowercase() in weak

        private fun pattern(text: String): Regex? =
            try { Regex(text, setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)) } catch (unread: PatternSyntaxException) { null }

        /** What a subject offers beside its words, as the engine's `suggestions`: a tag in brackets, and its numbers as any number. */
        fun suggestions(from: Person, subject: String): List<SuggestedCondition> = buildList {
            fun offer(offer: RuleOffer, field: RuleField, how: RuleHow, value: String) = add(SuggestedCondition(offer, RuleCondition(field, how, listOf(value))))
            val topic = RelatedMail.topic(subject).trim()
            offer(RuleOffer.SENDER, RuleField.FROM, RuleHow.IS, from.address)
            Regex("^\\[[^\\]]+]").find(topic)?.let { offer(RuleOffer.TAG, RuleField.SUBJECT, RuleHow.HAS, it.value) }
            val parts = topic.split(Regex("(?<=\\D)(?=\\d)|(?<=\\d)(?=\\D)")).map { part -> if (part.first().isDigit()) "\\d+" else part.replace(Regex("[\\\\.*+?()\\[\\]{}|^$]"), "\\\\$0") }
            if ("\\d+" in parts) offer(RuleOffer.SUBJECT_LIKE, RuleField.SUBJECT, RuleHow.PATTERN, parts.joinToString(""))
        }

        /** Whether [filter] catches one message; of the search words in Has the words, only those with a field here are looked at. */
        fun matches(one: SampleMessages.One, filter: MailFilter): Boolean {
            val message = one.thread.messages.first()
            val subject = one.row.subject
            fun said(people: List<Person>) = people.flatMap { listOf(it.name, it.address, "${it.name} <${it.address}>") }
            val from = said(listOf(message.from))
            val to = said(message.to)
            val cc = said(message.cc)
            // Where a word starts; `@linear.app` comes after a name.
            fun has(text: String, value: String) =
                Regex((if (value.startsWith("@")) "" else "(?<![\\p{L}\\p{N}])") + Regex.escape(value), RegexOption.IGNORE_CASE).containsMatchIn(text)
            fun isIn(texts: List<String>, line: FilterLine): Boolean = line.values.any { value ->
                texts.any { text ->
                    when (line.how.plain) {
                        RuleHow.HAS -> has(text, value)
                        RuleHow.IS -> text.equals(value, ignoreCase = true)
                        RuleHow.AT -> text.substringAfterLast('@').trimEnd('>').let { it.equals(value, ignoreCase = true) || it.endsWith(".$value", ignoreCase = true) }
                        RuleHow.STARTS -> text.startsWith(value, ignoreCase = true)
                        RuleHow.ENDS -> text.endsWith(value, ignoreCase = true)
                        else -> pattern(value)?.containsMatchIn(text) == true
                    }
                }
            }
            fun isSo(line: FilterLine): Boolean = when (line.field) {
                FilterField.From -> isIn(from, line)
                FilterField.To -> isIn(to, line)
                FilterField.Cc -> isIn(cc, line)
                FilterField.Recipient -> isIn(to + cc, line)
                FilterField.Subject -> isIn(listOf(subject), line)
                FilterField.Body -> isIn(listOf(message.text), line)
                FilterField.Text -> isIn(listOf(subject, message.text), line)
                FilterField.File -> isIn(message.attachments.map { it.name }, line)
                FilterField.Attachment -> message.attachments.isNotEmpty()
                FilterField.Words -> line.values.any { value ->
                    val asked = listOf(value.substringAfter(':').replace("\"", ""))
                    when (value.substringBefore(':', "").lowercase()) {
                        "" -> isIn(from + to + cc + subject + message.text, FilterLine(FilterField.Text, asked))
                        "from" -> isIn(from, FilterLine(FilterField.From, asked))
                        "to" -> isIn(to, FilterLine(FilterField.To, asked))
                        "subject" -> isIn(listOf(subject), FilterLine(FilterField.Subject, asked))
                        else -> true
                    }
                }
            }
            val ask = FilterSearch.ask(filter)
            val (exceptions, wanted) = ask.lines.partition { it.isException }
            fun catches(line: FilterLine) = isSo(line) != line.how.isNot
            return (if (ask.any) wanted.any(::catches) else wanted.all(::catches)) && exceptions.none(::catches)
        }
    }
}
