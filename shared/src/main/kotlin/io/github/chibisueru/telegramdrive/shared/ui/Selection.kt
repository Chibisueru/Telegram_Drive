package io.github.chibisueru.telegramdrive.shared.ui

/**
 * What's picked in a list, and where a Shift range starts from. The same rules for the drive,
 * music and notes, on the desktop and the phone. A value: each change gives a new one.
 */
data class Selection(val ids: Set<String> = emptySet(), val anchor: String? = null) {
    val isEmpty get() = ids.isEmpty()
    val size get() = ids.size
    operator fun contains(id: String) = id in ids

    /** Just this one. */
    fun only(id: String) = Selection(setOf(id), id)

    /** In or out; it becomes the anchor. */
    fun toggle(id: String) = Selection(if (id in ids) ids - id else ids + id, id)

    /** From the anchor to [id], in the list's [order]; [add] keeps what was picked before. The anchor stays. */
    fun range(order: List<String>, id: String, add: Boolean = false): Selection {
        val to = order.indexOf(id)
        val from = anchor?.let { order.indexOf(it) }?.takeIf { it >= 0 } ?: return only(id)
        if (to < 0) return this
        val span = order.subList(minOf(from, to), maxOf(from, to) + 1)
        return Selection(if (add) ids + span else span.toSet(), anchor)
    }

    fun all(order: List<String>) = Selection(order.toSet(), anchor ?: order.firstOrNull())

    /** Without what's no longer in the list (deleted, moved away, filtered out). */
    fun within(order: Collection<String>): Selection {
        val keep = ids.filterTo(LinkedHashSet()) { it in order }
        return if (keep.size == ids.size) this else Selection(keep, anchor?.takeIf { it in order })
    }

    /** A mouse click: plain picks only this, Ctrl adds or removes it, Shift picks a range (Ctrl+Shift adds one). */
    fun click(id: String, order: List<String>, ctrl: Boolean, shift: Boolean): Selection = when {
        shift -> range(order, id, add = ctrl)
        ctrl -> toggle(id)
        else -> only(id)
    }

    /**
     * A tap on the phone. A long press starts picking (or adds and removes once picking); while
     * picking, a tap does the same. Null: a plain tap with nothing picked, which opens the item.
     */
    fun tap(id: String, long: Boolean): Selection? = if (long || !isEmpty) toggle(id) else null

    companion object {
        val NONE = Selection()

        /** What a selection box covers: [under] the box, added to [base] (what was picked when the box started) with Ctrl, else in its place. */
        fun boxed(base: Selection, under: Collection<String>, add: Boolean): Selection =
            Selection(if (add) base.ids + under else under.toSet(), under.firstOrNull() ?: base.anchor)
    }
}
