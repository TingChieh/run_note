package com.tingchieh.runnote.recording

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider

class FakeClock(var wall: Long = 1_796_000_000_000, var elapsed: Long = 10_000) : RecordingClock {
    override fun wallMs() = wall
    override fun elapsedMs() = elapsed

    fun advance(ms: Long) {
        wall += ms
        elapsed += ms
    }
}

fun inMemoryRecordingDb(): RecordingDatabase =
    Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RecordingDatabase::class.java)
        .allowMainThreadQueries()
        .build()

fun sessionIds(): () -> String {
    var n = 0
    return { "%08d-0000-4000-8000-000000000000".format(++n) }
}

/** A fix [metersNorth] metres north of a fixed origin in Shanghai, at [timeMs]. */
fun runFix(metersNorth: Double, timeMs: Long, accuracy: Float = 5f) =
    LocationFix(31.2300 + metersNorth / 111_195.0, 121.4700, timeMs, accuracy, 10.0)

fun inMemoryRecordingStateDb(): RecordingStateDatabase =
    Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RecordingStateDatabase::class.java)
        .allowMainThreadQueries()
        .build()
