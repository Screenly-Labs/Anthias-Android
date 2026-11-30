package io.screenly.anthias.android.backend.models

import java.time.Instant

const val MILLIS_PER_SECOND = 1000L
const val MICROS_PER_MILLI = 1000L
const val MICROS_PER_SECOND = 1_000_000L
private const val NANOS_PER_MICRO = 1000

/**
 * Asset dates are kept in epoch **microseconds**, as Anthias (Django) keeps
 * them. A controller compares the dates a screen returns with its own to
 * the microsecond, so rounding to milliseconds made every publish re-send
 * assets created in the Anthias UI.
 */
fun Instant.toEpochMicros(): Long =
    Math.addExact(Math.multiplyExact(epochSecond, MICROS_PER_SECOND), (nano / NANOS_PER_MICRO).toLong())

fun instantOfMicros(micros: Long): Instant =
    Instant.ofEpochSecond(
        Math.floorDiv(micros, MICROS_PER_SECOND),
        Math.floorMod(micros, MICROS_PER_SECOND) * NANOS_PER_MICRO
    )
