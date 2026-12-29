package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.BackupReview
import dev.metalcated.mirador.core.FilterMatches
import dev.metalcated.mirador.core.FilterProblem
import dev.metalcated.mirador.core.MailFilter
import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.core.RuleCondition
import dev.metalcated.mirador.core.SuggestedCondition
import dev.metalcated.mirador.core.SyncResult
import dev.metalcated.mirador.core.ThreadRow
import dev.metalcated.mirador.engine.MailEngine

/**
 * [FakeEngine] with mail filters, as the engine's `filters.rs` answers: kept by account in
 * order, refused for the reasons it has, counted and applied as a test says. Reading the list
 * and asking for a problem are not in [calls].
 */
class FilterEngine(val base: FakeEngine) : MailEngine by base {
    val calls = mutableListOf<String>()
    val lists = mutableMapOf<String, List<MailFilter>>()
    var most = 200

    /** What the engine says of a search, or a rule's first value, by its text; else whether there is one. */
    val problems = mutableMapOf<String, FilterProblem>()
    val matching = mutableMapOf<String, UInt>()
    var applied = 0u
    val swept = mutableMapOf<String, UInt>()

    /** The rows of what matches, the first ones of [matching]; and whether that is all there is. */
    var found: List<ThreadRow> = emptyList()
    var foundAll = true

    /** What the engine offers for a filter like a row, by its id; and what it says of the row itself. */
    val offered = mutableMapOf<String, List<SuggestedCondition>>()
    var fits: Boolean? = null
    var sync = SyncResult("c", emptyList(), emptyList(), emptyList(), 0u, notify = true, expired = false)

    /** Called once as a count, a search or an apply is asked: a test acting meanwhile. */
    var onNetwork: (() -> Unit)? = null
    private val failing = mutableMapOf<String, MiradorException>()
    private var made = 0

    fun fail(method: String, error: MiradorException = MiradorException.Offline()) {
        failing[method] = error
    }

    private fun called(method: String, vararg args: Any?) {
        calls += (listOf(method) + args).joinToString(" ")
        failing.remove(method)?.let { throw it }
    }

    override fun filters(accountId: String): List<MailFilter> = lists[accountId].orEmpty()

    override fun filterProblem(accountId: String, filter: MailFilter): FilterProblem? {
        failing.remove("filterProblem")?.let { throw it }
        val acts = filter.archive || filter.markRead || filter.star || filter.trash || filter.moveTo != null || filter.labelIds.isNotEmpty()
        return problems[asked(filter)]
            ?: FilterProblem.TooLong.takeIf { filter.rule.toString().encodeToByteArray().size > 500 }
            ?: FilterProblem.NotASearch.takeIf { filter.query.isEmpty() && filter.rule == null }
            ?: FilterProblem.NoAction.takeIf { !acts }
            ?: FilterProblem.TooMany.takeIf { filters(accountId).size >= most && filters(accountId).none { it.id == filter.id } }
    }

    override fun saveFilter(accountId: String, filter: MailFilter): MailFilter {
        called("save", accountId, filter.id.ifEmpty { "new" }, asked(filter))
        val saved = if (filter.id.isEmpty()) filter.copy(id = "n${++made}") else filter
        val list = filters(accountId)
        lists[accountId] = if (list.any { it.id == saved.id }) list.map { if (it.id == saved.id) saved else it } else list + saved
        return saved
    }

    override fun deleteFilter(accountId: String, filterId: String) {
        called("delete", accountId, filterId)
        lists[accountId] = filters(accountId).filter { it.id != filterId }
    }

    override fun moveFilter(accountId: String, filterId: String, to: UInt) {
        called("move", accountId, filterId, to)
        val list = filters(accountId).toMutableList()
        val filter = list.removeAt(list.indexOfFirst { it.id == filterId })
        list.add(minOf(to.toInt(), list.size), filter)
        lists[accountId] = list
    }

    /** A filter's search; else its rule, each line as its field, how it is compared and its values. */
    private fun asked(filter: MailFilter): String {
        val rule = filter.rule ?: return filter.query
        fun said(conditions: List<RuleCondition>) = conditions.map { "${it.field} ${it.how} ${it.values.joinToString("|")}" }
        return said(rule.`when`).joinToString(if (rule.any) " or " else " and ") + said(rule.unless).joinToString("") { " not $it" }
    }

    override fun filterMatches(accountId: String, filter: MailFilter, limit: UInt): FilterMatches {
        called("count", accountId, asked(filter))
        onNetwork?.also { onNetwork = null }?.invoke()
        return FilterMatches(found.take(limit.toInt()), matching[asked(filter)] ?: 0u, foundAll)
    }

    override fun filterMatchesMessage(accountId: String, rowId: String, filter: MailFilter): Boolean? = fits

    override fun suggestConditions(accountId: String, rowId: String): List<SuggestedCondition> = offered[rowId].orEmpty()

    override fun applyFilter(accountId: String, filter: MailFilter): UInt {
        called("apply", accountId, filter.id)
        onNetwork?.also { onNetwork = null }?.invoke()
        return applied
    }

    override fun sweepFilters(accountId: String): UInt {
        called("sweep", accountId)
        return swept[accountId] ?: 0u
    }

    override fun checkForChanges(accountId: String, cursor: String?): SyncResult = sync

    override fun importSettingsBackup(bytes: ByteArray): BackupReview {
        lists["i1"] = filters("i1") + filter("from:backup", id = "b1")
        return BackupReview(emptyList(), emptyList(), emptyList(), filters = 1u)
    }

    companion object {
        fun filter(
            query: String, id: String = "", archive: Boolean = false, star: Boolean = true,
            labelIds: List<String> = emptyList(), moveTo: String? = null, trash: Boolean = false,
        ) = MailFilter(id, query, archive = archive, markRead = false, star = star, labelIds = labelIds, moveTo = moveTo, trash = trash, madeMs = 5)
    }
}
