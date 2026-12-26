package com.plainbee.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

val istanbul: ZoneId = ZoneId.of("Europe/Istanbul")

/** The sites send far more fields than this app reads. */
val ninovaJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/** İTÜ's sites give local Istanbul times without a zone, some with seconds. */
object IstanbulTime : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("IstanbulTime", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Instant {
        val text = decoder.decodeString()
        try {
            return LocalDateTime.parse(text.take(16)).atZone(istanbul).toInstant()
        } catch (error: DateTimeParseException) {
            throw SerializationException("Not a date: $text", error)
        }
    }

    override fun serialize(encoder: Encoder, value: Instant) =
        encoder.encodeString(LocalDateTime.ofInstant(value, istanbul).toString())
}

/** Without the stray spaces İTÜ's services leave in names. */
val String.tidied: String get() = split(whitespace).filter(String::isNotEmpty).joinToString(" ")
private val whitespace = Regex("[\\s\\u00a0]+")
