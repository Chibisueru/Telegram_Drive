package io.github.chibisueru.telegramdrive.desktop

import io.github.chibisueru.telegramdrive.desktop.data.DriveIndex
import io.github.chibisueru.telegramdrive.shared.music.MusicData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** Music data from a newer version: what this one doesn't know comes back out as it went in. */
class UnknownFieldsTest {
    // The apps' own settings (ignoreUnknownKeys is still there, for files written before).
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = true; encodeDefaults = true }

    private val newer = """{
        "folders": ["m"],
        "playlists": [{"id": "p", "name": "Mix", "createdAt": 1, "songs": ["a"], "color": "#ff0000", "pinned": true}],
        "tags": {"a": {"title": "A", "durationMs": 1000, "bpm": 128, "lyrics": {"lang": "en"}}, "b": {"title": "B", "mood": "calm"}},
        "liked": ["a"],
        "likedAt": {"a": 5},
        "dupes": {"merged": [["a", "c"]], "preferred": {"a": "c"}},
        "playCounts": {"a": 12},
        "queue": {"ids": ["a", "b"], "at": 1}
    }"""

    private fun JsonObject.obj(vararg path: String): JsonObject = path.fold(this) { o, k -> o[k]!!.jsonObject }

    private fun assertKept(o: JsonObject, what: String) {
        assertEquals("12", o.obj("playCounts")["a"]!!.jsonPrimitive.content, "$what: a new top-level field")
        assertEquals("1", o.obj("queue")["at"]!!.jsonPrimitive.content, "$what: a new object")
        val p = o["playlists"]!!.jsonArray.single { it.jsonObject["id"]!!.jsonPrimitive.content == "p" }.jsonObject
        assertEquals("#ff0000", p["color"]!!.jsonPrimitive.content, "$what: inside a playlist")
        assertEquals("128", o.obj("tags", "a")["bpm"]!!.jsonPrimitive.content, "$what: inside a song's tags")
        assertEquals("en", o.obj("tags", "a", "lyrics")["lang"]!!.jsonPrimitive.content, "$what: nested deeper")
        assertEquals("c", o.obj("dupes", "preferred")["a"]!!.jsonPrimitive.content, "$what: inside the duplicate decisions")
    }

    @Test fun `an older build keeps what a newer one wrote`() {
        val read = json.decodeFromString(MusicData.serializer(), newer)
        assertKept(json.parseToJsonElement(json.encodeToString(MusicData.serializer(), read)).jsonObject, "read and written")

        // Changed here (a playlist renamed, a like, a pruned file), then merged with the server's newer copy.
        val local = read.copy(playlists = read.playlists.map { it.copy(name = "Road") }, liked = listOf("a", "b")).pruned(setOf("a", "b", "c"))
        val merged = MusicData.merge(read, local, read)
        val out = json.parseToJsonElement(json.encodeToString(MusicData.serializer(), merged)).jsonObject
        assertKept(out, "merged")
        assertEquals("Road", out["playlists"]!!.jsonArray.single().jsonObject["name"]!!.jsonPrimitive.content, "this version's own change is in")
        assertKept(json.parseToJsonElement(json.encodeToString(MusicData.serializer(), MusicData.adopt(MusicData(), read))).jsonObject, "taken over")

        // Kept on the computer inside its index file, and read back after a restart.
        val index = json.decodeFromString(DriveIndex.serializer(), json.encodeToString(DriveIndex.serializer(), DriveIndex(music = merged)))
        assertKept(json.parseToJsonElement(json.encodeToString(MusicData.serializer(), index.music!!)).jsonObject, "after a restart")
    }

    @Test fun `this version's fields win over leftovers`() {
        val read = json.decodeFromString(MusicData.serializer(), newer)
        val out = json.parseToJsonElement(json.encodeToString(MusicData.serializer(), read.copy(folders = listOf("x")))).jsonObject
        assertEquals("x", out["folders"]!!.jsonArray.single().jsonPrimitive.content)
    }
}
