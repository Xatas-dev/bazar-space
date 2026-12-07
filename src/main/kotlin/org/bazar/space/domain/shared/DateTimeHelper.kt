package org.bazar.space.domain.shared

import java.time.Instant
import java.time.temporal.ChronoUnit

object DateTimeHelper {
    fun now(): Instant = Instant.now().truncatedTo(ChronoUnit.MICROS)
}
