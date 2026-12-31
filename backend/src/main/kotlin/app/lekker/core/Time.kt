package app.lekker.core

import java.time.LocalDate
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset

private val madeAt = ThreadLocal<OffsetDateTime?>()

/** The time, or inside [actingAt] the time being acted at. */
fun now(): OffsetDateTime = madeAt.get() ?: OffsetDateTime.now(ZoneOffset.UTC)

/**
 * The time by the server's own clock, even inside [actingAt]. For anything that expires: how long ago a change was
 * made is the phone's word, and mustn't bring back an old session or invite.
 */
fun realNow(): OffsetDateTime = OffsetDateTime.now(ZoneOffset.UTC)

/** Runs [block] as if it was [time], for a change that was made offline and is only arriving now. */
suspend fun <T> actingAt(time: OffsetDateTime, block: suspend () -> T): T = withContext(madeAt.asContextElement(time)) { block() }

private val YEARS = 1900..2200

/** A date written like 2026-12-17, or null when it isn't one or is so far away that the database couldn't keep it. */
fun readDate(text: String?): LocalDate? = runCatching { LocalDate.parse(text) }.getOrNull()?.takeIf { it.year in YEARS }

/** A moment written like 2026-12-17T18:30:00Z, or null as for [readDate]. */
fun readInstant(text: String): OffsetDateTime? = runCatching { Instant.parse(text).utc() }.getOrNull()?.takeIf { it.year in YEARS }

fun OffsetDateTime.iso(): String = toInstant().toString()

/** The day it was where the server is. */
fun OffsetDateTime.day(): LocalDate = atZoneSameInstant(ZoneId.systemDefault()).toLocalDate()

fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)
