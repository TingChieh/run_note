package com.tingchieh.runnote.testing

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** A fixed instant whose time zone the test can change, like a device crossing time zones. */
class MutableZoneClock(private val instant: Instant, var zoneId: ZoneId) : Clock() {
    override fun getZone(): ZoneId = zoneId
    override fun withZone(zone: ZoneId): Clock = MutableZoneClock(instant, zone)
    override fun instant(): Instant = instant
}
