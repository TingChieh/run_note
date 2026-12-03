package com.tingchieh.runnote.recording

import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Before API 30 these four LocationListener callbacks are abstract. A listener that leaves
 * onProviderDisabled to the interface default crashes on API 29 the moment the user switches
 * location off (reproduced on the API 29 emulator), so FixListener must declare each of them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FixListenerTest {

    @Test
    fun declaresEveryCallbackThatIsAbstractBeforeApi30() {
        val preApi30Abstract = listOf(
            LocationListener::class.java.getMethod("onLocationChanged", Location::class.java),
            LocationListener::class.java.getMethod("onProviderEnabled", String::class.java),
            LocationListener::class.java.getMethod("onProviderDisabled", String::class.java),
            LocationListener::class.java.getMethod("onStatusChanged", String::class.java, Int::class.javaPrimitiveType, Bundle::class.java),
        )
        for (method in preApi30Abstract) {
            val impl = FixListener::class.java.getMethod(method.name, *method.parameterTypes)
            assertEquals(method.name, FixListener::class.java, impl.declaringClass)
        }
    }

    @Test
    fun forwardsFixesAndIgnoresProviderChanges() {
        val seen = mutableListOf<Double>()
        val listener: LocationListener = FixListener { seen += it.latitude }
        listener.onProviderDisabled(LocationManager.GPS_PROVIDER)
        listener.onProviderEnabled(LocationManager.GPS_PROVIDER)
        @Suppress("DEPRECATION")
        listener.onStatusChanged(LocationManager.GPS_PROVIDER, 2, null)
        listener.onLocationChanged(Location(LocationManager.GPS_PROVIDER).apply { latitude = 31.23 })
        assertEquals(listOf(31.23), seen)
    }
}
