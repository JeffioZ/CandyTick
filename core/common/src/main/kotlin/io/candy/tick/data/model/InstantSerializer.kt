package io.candy.tick.data.model

import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** ISO-8601 文本 ↔ Instant（原生 java.time，不引库） */
object InstantSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Instant =
        parseInstant(decoder.decodeString()) ?: Instant.EPOCH

    override fun serialize(encoder: Encoder, value: Instant) =
        encoder.encodeString(value.toString())
}

/** 宽松解析：优先 Instant（Z 结尾），兜底带偏移的 OffsetDateTime */
fun parseInstant(source: String?): Instant? = source?.let {
    runCatching { Instant.parse(it) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull()
}
