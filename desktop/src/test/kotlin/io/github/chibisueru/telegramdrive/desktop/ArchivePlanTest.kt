package io.github.chibisueru.telegramdrive.desktop

import io.github.chibisueru.telegramdrive.shared.ArchivePlan
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where things go inside a downloaded archive. */
class ArchivePlanTest {
    private data class D(val name: String, val subs: List<D> = emptyList(), val files: List<String> = emptyList())

    @Test fun namesNeverClash() {
        val a = D("Trip", listOf(D("B"), D("a/b")), listOf("x.jpg", "X.jpg"))
        val plan = ArchivePlan.plan(listOf(a, D("trip")), listOf("Trip", "n.txt", "n.txt"), D::name, { it }, D::subs, D::files)
        assertEquals(
            listOf("Trip/", "Trip/a-b/", "Trip/B/", "Trip/X.jpg", "Trip/x (2).jpg", "trip (2)/", "Trip (3)", "n.txt", "n (2).txt"),
            plan.map { it.path },
        )
        assertEquals("Photos", ArchivePlan.name("Photos", "Drive")); assertEquals("Drive", ArchivePlan.name(null, "Drive"))
        assertEquals("Telegram Drive", ArchivePlan.name(null, null))
    }
}
