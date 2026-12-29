package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.InboxSorting
import dev.metalcated.mirador.core.SortedKind
import dev.metalcated.mirador.core.SortingStrength

/**
 * How strict Focused is, and the kinds of mail set apart from what that says, as the engine
 * has it (iOS: SampleRules): a kind is set only while it is not as the strength has it by
 * itself. For [SampleEngine].
 */
class SampleRules {
    private var strength = SortingStrength.BALANCED
    private val own = mutableMapOf<SortedKind, Boolean>()

    val sorting: InboxSorting
        get() = InboxSorting(
            strength = strength,
            newsletters = takes(SortedKind.NEWSLETTERS), promotions = takes(SortedKind.PROMOTIONS),
            lists = takes(SortedKind.LISTS), receipts = takes(SortedKind.RECEIPTS),
        )

    fun set(strength: SortingStrength): InboxSorting {
        this.strength = strength
        for ((kind, on) in own.toMap()) set(kind, on)
        return sorting
    }

    fun set(kind: SortedKind, on: Boolean): InboxSorting {
        if (on == byItself(kind)) own -= kind else own[kind] = on
        return sorting
    }

    private fun takes(kind: SortedKind) = own[kind] ?: byItself(kind)

    private fun byItself(kind: SortedKind) = when (kind) {
        SortedKind.NEWSLETTERS, SortedKind.PROMOTIONS -> true
        SortedKind.LISTS -> strength != SortingStrength.RELAXED
        SortedKind.RECEIPTS -> strength == SortingStrength.STRICT
    }
}
