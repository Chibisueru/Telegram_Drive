package io.github.chibisueru.telegramdrive.data

import io.github.chibisueru.telegramdrive.shared.music.MusicData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.File

/** The music library's folders, playlists and tags, on this phone. [IndexSync] shares them with the other devices. */
class MusicStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _data = MutableStateFlow(runCatching { json.decodeFromString<MusicData>(file.readText()) }.getOrDefault(MusicData()))
    val data: StateFlow<MusicData> = _data

    @Synchronized
    fun update(change: (MusicData) -> MusicData) {
        val next = change(_data.value)
        if (next == _data.value) return
        _data.value = next
        runCatching {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(json.encodeToString(next))
            tmp.renameTo(file)
        }
    }

    fun toJson(data: MusicData) = JSONObject(json.encodeToString(data))

    /** Null when the index was written by a version without a music library. */
    fun parse(index: JSONObject): MusicData? =
        index.optJSONObject("music")?.let { o -> runCatching { json.decodeFromString<MusicData>(o.toString()) }.getOrNull() }
}
