package dev.metalcated.mirador.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Labels as a tree, the same for every kind of account: a name is its path (iOS: LabelTreeTests). */
class LabelTreeTest {
    private fun labels(vararg names: String) = names.mapIndexed { index, name -> MailLabel("L$index", name, index) }

    @Test fun aParentComesJustBeforeTheLabelsInsideIt() {
        val tree = LabelTree.nodes(labels("Travel", "Finance/Taxes", "Finance", "Finance Old", "Finance/Investing", "Finance/Investing/Bonds"))
        assertEquals(listOf("Finance", "Investing", "Bonds", "Taxes", "Finance Old", "Travel"), tree.map { it.own })
        assertEquals(listOf(0, 1, 2, 1, 0, 0), tree.map { it.depth })
        assertEquals(listOf(true, true, false, false, false, false), tree.map { it.hasInside })
        assertEquals("Finance/Investing", tree[2].parent)
        // A label shares the tint of the label at the top it is in.
        assertTrue(tree.take(4).all { it.tintIndex == 0 })
        assertEquals(1, tree[4].tintIndex)
        assertEquals(2, tree[5].tintIndex)
    }

    @Test fun aLabelInsideTheInboxIsOneStepInUnderItsOwnName() {
        val all = labels("INBOX/Trips/2026", "INBOX/Trips", "Work", "Work/INBOX")
        val (inside, others) = LabelTree.nodes(all, inbox = "INBOX").partition { it.inInbox }
        assertEquals(listOf("Trips", "2026"), inside.map { it.own })
        assertEquals(listOf(1, 2), inside.map { it.depth })
        assertEquals(listOf("INBOX", "INBOX/Trips"), inside.map { it.parent })
        // "Work/INBOX" is in Work: only a name that starts at the inbox is in it.
        assertEquals(listOf("Work", "INBOX"), others.map { it.own })
        assertEquals(listOf(0, 1), others.map { it.depth })
        // Where none are kept in the inbox, a name is what it says.
        assertEquals("INBOX/Trips", LabelTree.nodes(all).first().own)
        assertFalse(LabelTree.nodes(all).any { it.inInbox })
        assertFalse(LabelTree.isInInbox("INBOX/", "INBOX"))
        assertFalse(LabelTree.isInInbox("INBOX", "INBOX"))
    }

    @Test fun aSlashInANameSaysWhatItDoes() {
        assertNull(LabelTree.slash("Orders", "Orders", was = "Orders"))
        assertNull(LabelTree.slash("Orders", "INBOX/Orders", was = null))
        // The label would go inside itself.
        assertEquals(LabelTree.Slash.Itself, LabelTree.slash("Orders/Shipped", "Orders/Shipped", was = "Orders"))
        assertEquals(LabelTree.Slash.Itself, LabelTree.slash("Orders/Shipped", "INBOX/Orders/Shipped", was = "INBOX/Orders"))
        // It goes inside another.
        assertEquals(LabelTree.Slash.Nests("Shipped", "Orders"), LabelTree.slash("Orders/Shipped", "Orders/Shipped", was = null))
        assertEquals(LabelTree.Slash.Nests("c", "a / b"), LabelTree.slash("a / b / c", "a / b / c", was = "Orders"))
        // Edited for its colour alone, a name that has one already says nothing.
        assertNull(LabelTree.slash("Travel/2026", "Travel/2026", was = "Travel/2026"))
    }

    @Test fun aLabelUnderANameThatIsNoLabelStaysAtTheTop() {
        val tree = LabelTree.nodes(labels("Travel/2026"))
        assertEquals(0, tree.first().depth)
        assertEquals("Travel/2026", tree.first().own)
    }

    @Test fun aLabelCannotGoInsideItself() {
        val tree = LabelTree.nodes(labels("Finance", "Finance/Investing", "Finance/Investing/Bonds", "Finance/Taxes"), leaving = "Finance/Investing")
        assertEquals(listOf("Finance", "Finance/Taxes"), tree.map { it.label.name })
    }

    @Test fun theLabelsInsideMoveAlong() {
        assertEquals("Money/Finance", LabelTree.renamed("Finance", "Finance", "Money/Finance"))
        assertEquals("Money/Investing/Bonds", LabelTree.renamed("Finance/Investing/Bonds", "Finance", "Money"))
        assertNull(LabelTree.renamed("Finance Old", "Finance", "Money"))
        assertEquals("Finance / Investing", LabelTree.shown("Finance/Investing"))
    }

    @Test fun foldsHideTheLabelsInsideAndFollowARename() {
        val all = labels("Finance", "Finance/Investing", "Finance/Investing/Bonds", "Travel")
        val names = all.map { it.name }.toSet()
        var folds = LabelFolds.toggled("Finance", "a1", "")
        val tree = LabelTree.nodes(all)
        val hidden = tree.filter { LabelFolds.isHidden(it, "a1", names, folds) }.map { it.label.name }
        assertEquals(listOf("Finance/Investing", "Finance/Investing/Bonds"), hidden)
        // Another account's fold is its own.
        assertFalse(tree.any { LabelFolds.isHidden(it, "a2", names, folds) })

        folds = LabelFolds.renamed("Finance", "Money", "a1", names, folds)
        assertTrue(LabelFolds.isFolded("Money", "a1", folds))
        assertFalse(LabelFolds.isFolded("Finance", "a1", folds))
        folds = LabelFolds.toggled("Money", "a1", folds)
        assertTrue(folds.isEmpty())
    }

    @Test fun foldsKeepNoLabelName() {
        val folds = LabelFolds.toggled("Finance/Taxes", "a1", "")
        assertFalse("Finance" in folds)
        assertFalse("Taxes" in folds)
    }
}
