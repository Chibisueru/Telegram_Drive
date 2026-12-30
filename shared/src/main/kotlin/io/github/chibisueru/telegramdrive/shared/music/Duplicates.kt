package io.github.chibisueru.telegramdrive.shared.music

import kotlinx.serialization.Serializable

/**
 * What was decided about songs that look like copies, by file ID, so it holds across rescans,
 * moves and renames, and on every device. Each entry is one group of files.
 */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@kotlinx.serialization.KeepGeneratedSerializer
@Serializable(with = DupeDecisions.Serializer::class)
data class DupeDecisions(
    /** Kept all as one song: the library shows one, and plays the copy that suits. */
    val merged: List<List<String>> = emptyList(),
    /** Not the same song: never suggested together again. */
    val notDupes: List<List<String>> = emptyList(),
    @kotlinx.serialization.Transient val extra: kotlinx.serialization.json.JsonObject = NoExtra,
) {
    object Serializer : KeepUnknown<DupeDecisions>(generatedSerializer(), { it.extra }, { v, e -> v.copy(extra = e) })
    val isEmpty get() = merged.isEmpty() && notDupes.isEmpty()

    /** Without files that are gone; a group left with one file means nothing any more. */
    fun pruned(fileIds: Set<String>) = copy(
        merged = merged.map { g -> g.filter { it in fileIds } }.filter { it.size > 1 },
        notDupes = notDupes.map { g -> g.filter { it in fileIds } }.filter { it.size > 1 },
    )

    fun merge(group: Collection<String>): DupeDecisions {
        // Joins any merged group it touches, so a song is in one group only.
        val ids = group.toSet()
        val touching = merged.filter { g -> g.any { it in ids } }
        return copy(merged = merged - touching.toSet() + listOf((touching.flatten() + ids).distinct().sorted()), notDupes = notDupes.filter { !ids.containsAll(it) })
    }
    fun unmerge(group: Collection<String>) = copy(merged = merged.filter { g -> g.none { it in group } })
    fun dismiss(group: Collection<String>) = copy(notDupes = notDupes + listOf(group.distinct().sorted()))
    fun undismiss(group: Collection<String>) = copy(notDupes = notDupes.filter { it.toSet() != group.toSet() })

    companion object {
        /** Both sides' decisions: what either added, without what one took back. */
        fun merge3(base: DupeDecisions, local: DupeDecisions, remote: DupeDecisions): DupeDecisions {
            fun pick(b: List<List<String>>, l: List<List<String>>, r: List<List<String>>): List<List<String>> {
                val key = { g: List<String> -> g.sorted().joinToString(",") }
                val bk = b.map(key).toSet(); val lk = l.associateBy(key); val rk = r.associateBy(key)
                return (lk.keys + rk.keys).filter { k -> (k in lk && k in rk) || (k !in bk) }.map { lk[it] ?: rk.getValue(it) }
            }
            return DupeDecisions(pick(base.merged, local.merged, remote.merged), pick(base.notDupes, local.notDupes, remote.notDupes))
        }
    }
}

/** One copy's facts, for telling copies apart. */
data class Copy(val song: Song, val folderPath: String) {
    val format: String get() = song.file.name.substringAfterLast('.', "").uppercase().ifEmpty { song.file.mimeType.substringAfter('/').uppercase() }
    val lossless: Boolean get() = format.lowercase() in Duplicates.LOSSLESS
    /** Average kbit/s: size over length (no tag needed). */
    val kbps: Int get() = if (song.durationMs > 0) (song.file.size * 8 / song.durationMs).toInt() else 0
}

/** Songs that look like the same song. [exact]: lengths within [Duplicates.CLOSE_MS]. */
data class DupeGroup(val key: String, val exact: Boolean, val songs: List<Song>) {
    val ids: Set<String> = songs.map { it.id }.toSet()
}

object Duplicates {
    const val CLOSE_MS = 2_000L
    val LOSSLESS = setOf("flac", "wav", "aiff", "aif", "alac", "ape", "wv", "dsf", "dff")

    private val featuring = Regex("""\s*(,\s|;|&|\s(feat\.?|ft\.?|featuring|with|x)\s).*""", RegexOption.IGNORE_CASE)
    /** Edition words that don't make another recording: only these are let go, and only for possible duplicates. */
    private val edition = Regex(
        """\s*[(\[]\s*(\d{4}\s+)?(remaster(ed)?|digital(ly)? remaster(ed)?|explicit|clean|deluxe|expanded|bonus track|anniversary|special edition)\b[^)\]]*[)\]]|\s+-\s+(\d{4}\s+)?remaster(ed)?(\s+\d{4})?(\s+version)?$""",
        RegexOption.IGNORE_CASE,
    )

    private fun plain(s: String) = s.lowercase().replace("&", " and ").replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
    fun titleKey(title: String) = plain(title)
    fun looseTitleKey(title: String) = plain(edition.replace(title, ""))
    fun artistKey(artist: String) = plain(artist.replace(featuring, ""))

    /**
     * Groups of songs that look alike: same title and main artist. Those whose lengths are within
     * two seconds are duplicates; songs with the same title (also once edition words like
     * "(Remastered 2011)" are let go) but other lengths are possible duplicates. A song kept as one
     * with others counts once; a group decided "not duplicates" isn't suggested again, unless a
     * new copy joins it.
     */
    fun find(songs: Collection<Song>, decisions: DupeDecisions): List<DupeGroup> {
        val tagged = songs.filter { it.tags?.title != null && !it.artist.isNullOrBlank() }
        // A merged group is one unit; its songs are only looked at through the first of them.
        val unitOf = HashMap<String, String>()
        for (g in decisions.merged) { val first = g.minOrNull() ?: continue; g.forEach { unitOf[it] = first } }
        fun unit(s: Song) = unitOf[s.id] ?: s.id
        val dismissed = decisions.notDupes.map { it.toSet() }
        fun decidedNot(ids: Set<String>) = dismissed.any { it.containsAll(ids) }

        val out = ArrayList<DupeGroup>()
        /** Which run of close lengths each song is in (one title, one artist). */
        val runOf = HashMap<String, Int>()
        var runs = 0
        for ((key, same) in tagged.groupBy { titleKey(it.title) + "\u0000" + artistKey(it.artist!!) }) {
            // Single-linkage by length: a chain of songs each within two seconds of the next.
            val sorted = same.filter { it.durationMs > 0 }.sortedBy { it.durationMs }
            var run = ArrayList<Song>()
            fun flush() {
                runs++; run.forEach { runOf[it.id] = runs }
                val units = run.map(::unit).toSet()
                if (units.size > 1) {
                    val ids = run.map { it.id }.toSet()
                    if (!decidedNot(ids)) out += DupeGroup(key + "\u0000" + run.first().durationMs, exact = true, run.toList())
                }
                run = ArrayList()
            }
            for (s in sorted) { if (run.isNotEmpty() && s.durationMs - run.last().durationMs > CLOSE_MS) flush(); run += s }
            flush()
        }
        for ((key, same) in tagged.groupBy { looseTitleKey(it.title) + "\u0000" + artistKey(it.artist!!) }) {
            if (same.map(::unit).toSet().size < 2) continue
            val ids = same.map { it.id }.toSet()
            // All one title and one length: that's a group of duplicates (or was decided as one), not more.
            if (ids.all { it in runOf } && ids.map { runOf[it] }.toSet().size == 1) continue
            if (decidedNot(ids)) continue
            out += DupeGroup("~$key", exact = false, same.sortedBy { it.durationMs })
        }
        return out
    }

    /** The copy that sounds best: lossless first, then the highest bitrate, then the biggest. */
    fun best(copies: Collection<Song>): Song = copies.maxWith(compareBy<Song> { Copy(it, "").lossless }.thenBy { Copy(it, "").kbps }.thenBy { it.file.size }.thenBy { it.id })
    fun smallest(copies: Collection<Song>): Song = copies.minWith(compareBy<Song> { it.file.size }.thenBy { it.id })

    // ---- Doing many at once ----

    sealed interface Rule {
        val label: String
        /** One lossless and one compressed copy (FLAC + Opus): kept as one. */
        data object LosslessPairs : Rule { override val label = "Lossless + compressed pairs (e.g. FLAC + Opus) → keep all as one" }
        /** Kept: the one copy under [folderId]; groups with none or several there are left alone. */
        data class KeepIn(val folderId: String, val folderName: String) : Rule { override val label = "Keep the copy in “$folderName”" }
        data object KeepBest : Rule { override val label = "Keep the best quality copy" }
        data object KeepSmallest : Rule { override val label = "Keep the smallest copy" }
    }

    /** What a rule does to one group: keep them all as one, or keep [keep] and trash the rest. */
    data class Outcome(val group: DupeGroup, val keepAll: Boolean, val keep: Song?) {
        val trashed: List<Song> get() = if (keepAll || keep == null) emptyList() else group.songs.filter { it.id != keep.id }
    }

    /** The groups [rule] changes, and how; [under] tells whether a song is in a folder (with its subfolders). */
    fun apply(rule: Rule, groups: List<DupeGroup>, under: (Song, String) -> Boolean): List<Outcome> = groups.mapNotNull { g ->
        when (rule) {
            Rule.LosslessPairs -> {
                val c = g.songs.map { Copy(it, "") }
                if (g.songs.size == 2 && c.count { it.lossless } == 1) Outcome(g, keepAll = true, keep = null) else null
            }
            is Rule.KeepIn -> g.songs.filter { under(it, rule.folderId) }.singleOrNull()?.let { Outcome(g, keepAll = false, keep = it) }
            Rule.KeepBest -> Outcome(g, keepAll = false, keep = best(g.songs))
            Rule.KeepSmallest -> Outcome(g, keepAll = false, keep = smallest(g.songs))
        }
    }
}
