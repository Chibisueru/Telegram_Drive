package io.github.chibisueru.telegramdrive.desktop

import io.github.chibisueru.telegramdrive.shared.ui.Selection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The picking rules shared by the drive, music and notes. */
class SelectionTest {
    private val order = listOf("a", "b", "c", "d", "e")

    @Test fun clicks() {
        var s = Selection.NONE.click("b", order, ctrl = false, shift = false)
        assertEquals(setOf("b"), s.ids)
        s = s.click("d", order, ctrl = false, shift = true)
        assertEquals(setOf("b", "c", "d"), s.ids, "Shift: from the anchor")
        s = s.click("a", order, ctrl = false, shift = true)
        assertEquals(setOf("a", "b"), s.ids, "the anchor stays where the range started")
        s = s.click("e", order, ctrl = true, shift = false)
        assertEquals(setOf("a", "b", "e"), s.ids, "Ctrl adds")
        s = s.click("b", order, ctrl = true, shift = false)
        assertEquals(setOf("a", "e"), s.ids, "Ctrl removes")
        s = s.click("c", order, ctrl = true, shift = true)
        assertEquals(setOf("a", "b", "c", "e"), s.ids, "Ctrl+Shift adds a range from the last Ctrl-click")
        assertEquals(setOf("c"), s.click("c", order, ctrl = false, shift = false).ids, "a plain click picks only that")
        assertEquals(setOf("d"), Selection.NONE.click("d", order, ctrl = false, shift = true).ids, "Shift with nothing picked")
    }

    @Test fun taps() {
        assertNull(Selection.NONE.tap("a", long = false), "a tap opens while nothing is picked")
        val s = Selection.NONE.tap("a", long = true)!!
        assertEquals(setOf("a"), s.ids, "a long press starts picking")
        assertEquals(setOf("a", "c"), s.tap("c", long = false)!!.ids, "then taps add")
        assertEquals(emptySet(), s.tap("a", long = false)!!.ids, "and take away")
    }

    @Test fun allBoxAndChanges() {
        val s = Selection.NONE.only("b")
        assertEquals(order.toSet(), s.all(order).ids)
        assertEquals(setOf("c", "d"), Selection.boxed(s, listOf("c", "d"), add = false).ids)
        assertEquals(setOf("b", "c", "d"), Selection.boxed(s, listOf("c", "d"), add = true).ids, "Ctrl keeps what was picked")
        val gone = Selection(setOf("a", "x"), "x").within(order)
        assertEquals(setOf("a"), gone.ids); assertNull(gone.anchor)
    }
}
