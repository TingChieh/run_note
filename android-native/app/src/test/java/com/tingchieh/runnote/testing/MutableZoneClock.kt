package com.tingchieh.runnote.testing

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** A clock whose instant or time zone tests can advance (midnight rollover or time-zone change). */
class MutableZoneClock(var currentInstant: Instant, var zoneId: ZoneId) : Clock() {
    override fun getZone(): ZoneId = zoneId
    override fun withZone(zone: ZoneId): Clock = MutableZoneClock(currentInstant, zone)
    override fun instant(): Instant = currentInstant
}
