package io.github.chibisueru.telegramdrive.shared.music

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Synced data written by a newer version may have fields this one doesn't know. They're kept
 * in the object's `extra` and written back as they came, so an older build never erases what a
 * newer one added. (Other formats than JSON: just the known fields.)
 */
abstract class KeepUnknown<T>(
    private val generated: KSerializer<T>,
    private val extraOf: (T) -> JsonObject,
    private val withExtra: (T, JsonObject) -> T,
) : KSerializer<T> {
    override val descriptor: SerialDescriptor get() = generated.descriptor
    private val known by lazy { (0 until descriptor.elementsCount).map { descriptor.getElementName(it) }.toSet() }

    override fun deserialize(decoder: Decoder): T {
        if (decoder !is JsonDecoder) return generated.deserialize(decoder)
        val o = decoder.decodeJsonElement().jsonObject
        val value = decoder.json.decodeFromJsonElement(generated, JsonObject(o.filterKeys { it in known }))
        val unknown = o.filterKeys { it !in known }
        return if (unknown.isEmpty()) value else withExtra(value, JsonObject(unknown))
    }

    override fun serialize(encoder: Encoder, value: T) {
        if (encoder !is JsonEncoder) return generated.serialize(encoder, value)
        val o = encoder.json.encodeToJsonElement(generated, value).jsonObject
        // What this version writes itself wins; the rest comes back unchanged.
        encoder.encodeJsonElement(JsonObject(extraOf(value).filterKeys { it !in known } + o))
    }
}

internal val NoExtra = JsonObject(emptyMap())
