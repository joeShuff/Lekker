package app.lekker.core

import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset

private val madeAt = ThreadLocal<OffsetDateTime?>()

/** The time, or inside [actingAt] the time being acted at. */
fun now(): OffsetDateTime = madeAt.get() ?: OffsetDateTime.now(ZoneOffset.UTC)

/** Runs [block] as if it was [time], for a change that was made offline and is only arriving now. */
suspend fun <T> actingAt(time: OffsetDateTime, block: suspend () -> T): T = withContext(madeAt.asContextElement(time)) { block() }

fun OffsetDateTime.iso(): String = toInstant().toString()
fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)
