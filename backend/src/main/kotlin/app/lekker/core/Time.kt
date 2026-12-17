package app.lekker.core

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset

fun now(): OffsetDateTime = OffsetDateTime.now(ZoneOffset.UTC)
fun OffsetDateTime.iso(): String = toInstant().toString()
fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)
