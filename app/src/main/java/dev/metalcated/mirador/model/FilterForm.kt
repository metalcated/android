package dev.metalcated.mirador.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.metalcated.mirador.core.FilterProblem
import dev.metalcated.mirador.core.MailFilter
import dev.metalcated.mirador.core.RuleHow
import dev.metalcated.mirador.core.RuleOffer
import dev.metalcated.mirador.core.SuggestedCondition
import dev.metalcated.mirador.core.ThreadRow
import java.util.concurrent.atomic.AtomicLong

/**
 * The mail a new filter is made from ("Filter messages like this"): who wrote it, and its
 * subject's words to tap. [rowId]: its row, or its conversation's, for the engine to look at it.
 */
class FilterSource(val address: String, subject: String, val rowId: String? = null) {
    val domain: String = address.substringAfterLast('@')

    /** Everyone there, as a value of From: the engine looks inside addresses, and `mail.com` alone is in `gmail.com` too. */
    val everyone: String = "@$domain"
    val words = SubjectWords(subject)
}

/** One line of a filter's page: its values so far, and what is being typed after them, which counts too. */
class FilterFormLine(
    val field: FilterField, values: List<String> = emptyList(), how: RuleHow = RuleHow.HAS,
    /** Mail that matches it is left alone. */
    val isException: Boolean = false,
) {
    val id: Long = ids.incrementAndGet()

    /** How its values are compared: one of the field's [FilterField.hows]. */
    var how: RuleHow by mutableStateOf(how)
        internal set
    var values: List<String> by mutableStateOf(values)
        internal set
    var typed: String by mutableStateOf("")
        internal set

    /** Its values, what is typed among them. */
    val all: List<String> get() = (values + FilterSearch.values(this.field, typed, how)).distinct()

    private companion object {
        val ids = AtomicLong()
    }
}

/** How much mail a filter's search catches now. */
sealed interface FilterCount {
    /** Nothing to say: no search yet, one that is refused, or the count failed (offline). */
    data object Unknown : FilterCount
    data object Counting : FilterCount

    /** [count] messages; [MOST] stands for that many or more. Not [isAll]: only the newest were looked at, and there may be more. */
    data class Known(val count: Int, val isAll: Boolean = true) : FilterCount

    companion object {
        const val MOST = 500
    }
}

/** Why a filter is not saved, said under the part it is about. */
enum class FilterRefusal { NeedsMatch, CannotUse, BadPattern, NeedsAction, TooMany, NotSaved }

/** What a filter does that is on or off. */
enum class FilterAction { Archive, Read, Star, Trash }

/** The mail a filter's search catches now, on its own page: null [rows] while it is being listed. */
data class CaughtMail(val rows: List<ThreadRow>? = null, val hasMore: Boolean = false, val failed: Boolean = false)

/**
 * A filter being made or changed (iOS: FilterForm): the lines mail must match, its exceptions
 * and what it does, as typed. The model keeps it while its page is up, so turning the phone loses nothing. A new
 * one has no [filter]; one made from a mail has its [source]. [hasLabels]: the account has
 * labels, several on a mail; else folders, and mail is moved to one. Main thread.
 */
class FilterForm(
    val accountId: String,
    val hasLabels: Boolean,
    val filter: MailFilter? = null,
    val source: FilterSource? = null,
    /** Called after each change (the model counts again). */
    private val changed: (FilterForm) -> Unit = {},
) {
    /** What mail must match, and after it or between, the exceptions ([FilterFormLine.isException]). */
    val lines = mutableStateListOf<FilterFormLine>()

    /** One of [wanted] is enough; else all of them must match. */
    var any by mutableStateOf(false)
        private set
    var archive by mutableStateOf(filter?.archive == true || (hasLabels && filter?.moveTo != null))
        private set
    var read by mutableStateOf(filter?.markRead == true)
        private set
    var star by mutableStateOf(filter?.star == true)
        private set
    var trash by mutableStateOf(filter?.trash == true)
        private set

    /** The labels it puts on, or the one folder it moves to; one that is gone stays until it is saved. */
    var places: List<String> by mutableStateOf(
        (filter?.labelIds.orEmpty() + listOfNotNull(filter?.moveTo)).distinct().let { if (hasLabels) it else it.take(1) },
    )
        private set

    /** Do it to the mail already there too, once saved. */
    var alsoExisting by mutableStateOf(false)

    var count: FilterCount by mutableStateOf(FilterCount.Unknown)
        internal set
    /** What [count] is of. */
    internal var counted: FilterMatch? = null

    /** The newest of the mail counted, for its page. */
    internal var found: List<ThreadRow>? = null

    /** Whether it matches the mail it is made from; null while that is not known. */
    var fits: Boolean? by mutableStateOf(null)
        internal set

    /** A pattern the engine cannot read, and why. */
    var badPattern: FilterProblem.BadPattern? by mutableStateOf(null)
        internal set

    /** What the engine offers for mail like the one it is made from, beside its sender and its subject's words. */
    var offers: List<SuggestedCondition> by mutableStateOf(emptyList())
        private set
    var refusal: FilterRefusal? by mutableStateOf(null)
        private set

    /** Bumped at each refusal: the same one again is shown and said again. */
    var refusals by mutableIntStateOf(0)
        private set
    var isSaving by mutableStateOf(false)
        internal set

    /** The mail it catches, while that page is over the form. */
    var caught: CaughtMail? by mutableStateOf(null)
        internal set

    /** The line to put the cursor in, once. */
    var focus: Long? by mutableStateOf(null)

    /** Where in the subject the words last tapped are. */
    private var tapped: IntRange? by mutableStateOf(null)

    /** What it asked when it was opened: written back as it is while its lines say the same. */
    private val opened: FilterAsk

    /** The filter it was when it was opened ([isChanged]). */
    private val first: MailFilter

    init {
        when {
            filter != null -> FilterSearch.ask(filter).let { ask ->
                any = ask.any
                ask.lines.forEach { lines += FilterFormLine(it.field, it.values, it.how, it.isException) }
            }
            source != null -> {
                lines += FilterFormLine(FilterField.From, listOf(source.address))
                if (source.words.words.isNotEmpty()) lines += FilterFormLine(FilterField.Subject)
            }
            else -> lines += FilterFormLine(FilterField.From).also { focus = it.id }
        }
        opened = asked()
        first = made(emptyList())
    }

    val isNew: Boolean get() = filter == null

    /** Something was written or picked since it was opened: only its own buttons and Back leave it then, not a tap beside its sheet or a pull. */
    val isChanged: Boolean get() = made(emptyList()) != first

    /** The lines mail must match. */
    val wanted: List<FilterFormLine> get() = lines.filterNot { it.isException }

    /** The lines that leave mail alone. */
    val exceptions: List<FilterFormLine> get() = lines.filter { it.isException }

    private fun asked(): FilterAsk {
        val asked = lines.map { FilterLine(it.field, it.all, it.how, it.isException) }.filterNot { it.isEmpty }
        return FilterAsk(asked, any && asked.count { !it.isException } > 1)
    }

    /** What it matches, as the engine keeps it. */
    val match: FilterMatch
        get() {
            val asked = asked()
            return if (filter != null && asked == opened) FilterMatch(filter.query, filter.rule) else FilterSearch.match(asked)
        }

    /** What it searches for, in the engine's words; empty where only a rule says it. */
    val query: String get() = match.query

    /**
     * The filter as it is saved, over the one it was: [known], the account's labels, leaves out
     * those that are gone (none known: each is taken to be there).
     */
    fun made(known: List<MailLabel>): MailFilter {
        val there = places.filter { id -> known.isEmpty() || known.any { it.id == id } }.takeUnless { trash }.orEmpty()
        val folder = if (hasLabels) null else there.firstOrNull()
        val match = match
        return MailFilter(
            id = filter?.id.orEmpty(), query = match.query, rule = match.rule,
            archive = archive && !trash && folder == null, markRead = read, star = star,
            labelIds = if (hasLabels) there else emptyList(), moveTo = folder, trash = trash,
            madeMs = filter?.madeMs ?: 0,
        )
    }

    // The search

    /** What can be added: not a field that has an empty line already, and once for what is asked once. */
    fun addable(isException: Boolean = false): List<FilterField> {
        val there = if (isException) exceptions else wanted
        return FilterField.entries.filter { field ->
            if (field == FilterField.Attachment) lines.none { it.field == field } else there.none { it.field == field && it.all.isEmpty() }
        }
    }

    /** A line for [field], with the cursor in it. */
    fun add(field: FilterField, isException: Boolean = false) {
        val line = FilterFormLine(field, isException = isException)
        lines += line
        if (field != FilterField.Attachment) focus = line.id
        change()
    }

    /** Any of the lines is enough, or all of them must match. */
    fun matchAny(on: Boolean) {
        any = on
        change()
    }

    /** Compares [line]'s values as [how] says. One value that becomes a pattern, or was one, goes back in the field, to be written on. */
    fun compare(line: FilterFormLine, how: RuleHow) {
        if (line.how == how) return
        val rewrites = (how.plain == RuleHow.PATTERN) != (line.how.plain == RuleHow.PATTERN) && line.typed.isBlank() && line.values.size == 1
        line.how = how
        if (rewrites) {
            line.typed = line.values.single()
            line.values = emptyList()
        }
        if (line.field != FilterField.Attachment) focus = line.id
        change()
    }

    fun remove(line: FilterFormLine) {
        lines -= line
        change()
    }

    /** What is typed in [line]; a comma or OR after a value makes it one. */
    fun type(line: FilterFormLine, text: String) {
        if (line.typed == text) return
        line.typed = text
        if (FilterSearch.endsValue(text, line.how)) return keep(line)
        change()
    }

    /** What is typed in [line] becomes a value of it (Return, a comma, +). */
    fun keep(line: FilterFormLine) {
        line.values = line.all
        line.typed = ""
        change()
    }

    fun remove(value: String, line: FilterFormLine) {
        line.values = line.values - value
        change()
    }

    /** Backspace with nothing typed: the last value goes. False when there is none. */
    fun removeLast(line: FilterFormLine): Boolean {
        if (line.typed.isNotEmpty() || line.values.isEmpty()) return false
        line.values = line.values.dropLast(1)
        change()
        return true
    }

    // From a mail

    /** The line the mail's chips fill: the first of its field that takes words as they are. */
    fun isSuggested(line: FilterFormLine): Boolean =
        source != null && line.how == RuleHow.HAS && wanted.firstOrNull { it.field == line.field && it.how == RuleHow.HAS } === line

    /** What the engine offers for the mail: only what the sender and the subject's words do not say already. */
    internal fun offer(suggested: List<SuggestedCondition>) {
        offers = suggested.filter { it.offer == RuleOffer.TAG || it.offer == RuleOffer.SUBJECT_LIKE || it.offer == RuleOffer.SENT_TO }
    }

    private fun lineOf(offered: SuggestedCondition): FilterFormLine? =
        wanted.firstOrNull { it.field.rule == offered.condition.field && it.how == offered.condition.how && it.all.containsAll(offered.condition.values) }

    fun takes(offered: SuggestedCondition): Boolean = lineOf(offered) != null

    /** A tap on what the engine offers: a line for it, in the place of an empty one of its field; or it goes again. */
    fun toggle(offered: SuggestedCondition) {
        val there = lineOf(offered)
        val field = FilterField.entries.first { it.rule == offered.condition.field }
        if (there != null) {
            there.values = there.all - offered.condition.values.toSet()
            there.typed = ""
            if (there.values.isEmpty()) {
                // The only line for the subject stays, for its words to tap.
                if (field == FilterField.Subject && wanted.count { it.field == field } == 1) there.how = RuleHow.HAS else lines -= there
            }
        } else {
            val empty = wanted.firstOrNull { it.field == field && it.all.isEmpty() }
            val line = empty ?: FilterFormLine(field).also { lines.add(lines.indexOfLast { !it.isException } + 1, it) }
            line.how = offered.condition.how
            line.values = offered.condition.values
        }
        change()
    }

    /** From takes in everyone of the sender's domain. */
    fun takesDomain(line: FilterFormLine): Boolean = source != null && line.all.any { it.equals(source.everyone, ignoreCase = true) }

    /** Anyone at the domain in the sender's place, or the sender alone again; the line's other values stay. */
    fun toggleDomain(line: FilterFormLine) {
        val source = source ?: return
        val (old, new) = if (takesDomain(line)) source.everyone to source.address else source.address to source.everyone
        val all = line.all
        val at = all.indexOfFirst { it.equals(old, ignoreCase = true) }
        line.values = (if (at < 0) all + new else all.mapIndexed { index, value -> if (index == at) new else value }).distinctBy { it.lowercase() }
        line.typed = ""
        change()
    }

    /** The subject's words picked now. */
    fun picked(line: FilterFormLine): IntRange? = source?.words?.picked(line.all, tapped)

    /** A tap on one of the subject's words: those picked are one value of [line], in its place. */
    fun tap(word: Int, line: FilterFormLine) {
        val words = source?.words ?: return
        val picked = picked(line)
        val next = words.tapped(word, picked)
        val old = picked?.let(words::phrase)
        val phrase = next?.let(words::phrase)
        val all = line.all
        val at = all.indexOfFirst { it.equals(old, ignoreCase = true) }
        line.values = when {
            at < 0 -> all + listOfNotNull(phrase)
            phrase == null -> all.filterIndexed { index, _ -> index != at }
            else -> all.mapIndexed { index, value -> if (index == at) phrase else value }
        }.distinctBy { it.lowercase() }
        line.typed = ""
        tapped = next
        change()
    }

    // What it does

    fun turn(action: FilterAction, on: Boolean) = act {
        when (action) {
            FilterAction.Archive -> archive = on
            FilterAction.Read -> read = on
            FilterAction.Star -> star = on
            FilterAction.Trash -> trash = on
        }
    }

    /** A tap on a label: on, or off. A folder takes the place of the one there; null is none. */
    fun pick(id: String?) = act {
        places = when {
            id == null -> emptyList()
            !hasLabels -> listOf(id)
            id in places -> places - id
            else -> places + id
        }
    }

    private fun act(change: () -> Unit) {
        change()
        refusal = null
    }

    // Refusals

    internal fun startSaving() {
        refusal = null
        isSaving = true
    }

    internal fun refuse(why: FilterRefusal) {
        refusal = why
        refusals += 1
    }

    private fun change() {
        refusal = null
        badPattern = null
        changed(this)
    }
}
