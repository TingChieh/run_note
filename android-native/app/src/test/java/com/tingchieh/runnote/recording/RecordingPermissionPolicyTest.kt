package com.tingchieh.runnote.recording

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Permission policy for recording, and an audit of what the packaged manifest actually requests
 * (Robolectric reads the merged manifest, so library-added permissions show up here too).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordingPermissionPolicyTest {

    @Test
    fun locationAccessCoversEveryGrantState() {
        fun access(fine: Boolean, coarse: Boolean, asked: Boolean, rationale: Boolean) =
            RecordingPermissionPolicy.locationAccess(fine, coarse, asked, rationale)
        assertEquals(LocationAccess.GRANTED, access(true, true, true, false))
        assertEquals(LocationAccess.NOT_REQUESTED, access(false, false, false, false))
        assertEquals(LocationAccess.DENIED_CAN_ASK, access(false, false, true, true))
        assertEquals(LocationAccess.DENIED_PERMANENTLY, access(false, false, true, false))
        assertEquals(LocationAccess.APPROXIMATE_CAN_ASK, access(false, true, true, true))
        assertEquals(LocationAccess.APPROXIMATE_SETTINGS, access(false, true, true, false))
    }

    @Test
    fun eachStateHasOneClearAction() {
        assertEquals(PermissionAction.NONE, RecordingPermissionPolicy.actionFor(LocationAccess.GRANTED))
        listOf(LocationAccess.NOT_REQUESTED, LocationAccess.DENIED_CAN_ASK, LocationAccess.APPROXIMATE_CAN_ASK).forEach {
            assertEquals(it.name, PermissionAction.REQUEST, RecordingPermissionPolicy.actionFor(it))
        }
        listOf(LocationAccess.DENIED_PERMANENTLY, LocationAccess.APPROXIMATE_SETTINGS).forEach {
            assertEquals(it.name, PermissionAction.OPEN_APP_SETTINGS, RecordingPermissionPolicy.actionFor(it))
        }
    }

    @Test
    fun startingNeedsPreciseLocationAndLocationServicesButNoFix() {
        assertTrue(RecordingPermissionPolicy.canStart(LocationAccess.GRANTED, locationEnabled = true))
        assertFalse(RecordingPermissionPolicy.canStart(LocationAccess.GRANTED, locationEnabled = false))
        LocationAccess.entries.filter { it != LocationAccess.GRANTED }.forEach {
            assertFalse(it.name, RecordingPermissionPolicy.canStart(it, locationEnabled = true))
        }
    }

    @Test
    fun theRequestIsFineAndCoarsePlusNotificationsOnlyWhereNeeded() {
        val location = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        assertArrayEquals(location, RecordingPermissionPolicy.permissionsToRequest(29, notificationsGranted = false))
        assertArrayEquals(location, RecordingPermissionPolicy.permissionsToRequest(33, notificationsGranted = true))
        assertArrayEquals(
            location + Manifest.permission.POST_NOTIFICATIONS,
            RecordingPermissionPolicy.permissionsToRequest(36, notificationsGranted = false),
        )
        RecordingPermissionPolicy.permissionsToRequest(36, notificationsGranted = false).forEach {
            assertFalse(it, it.contains("BACKGROUND"))
        }
    }

    @Test
    fun theMergedManifestRequestsExactlyTheAuditedPermissions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        @Suppress("DEPRECATION")
        val requested = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toSet()
        val health = requested.filter { it.startsWith("android.permission.health.") }.toSet()
        assertEquals(12, health.size)
        assertTrue(health.all { it.startsWith("android.permission.health.READ_") })
        assertEquals(
            setOf(
                "android.permission.INTERNET",
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.ACCESS_FINE_LOCATION",
                "android.permission.ACCESS_COARSE_LOCATION",
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_LOCATION",
                "android.permission.POST_NOTIFICATIONS",
                "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
            ),
            requested - health,
        )
        for (forbidden in listOf(
            "ACCESS_BACKGROUND_LOCATION", "WAKE_LOCK", "RECEIVE_BOOT_COMPLETED", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
            "ACCESS_WIFI_STATE", "FOREGROUND_SERVICE_HEALTH", "ACTIVITY_RECOGNITION", "SYSTEM_ALERT_WINDOW",
        )) {
            assertFalse(forbidden, requested.any { it.endsWith(forbidden) })
        }
    }

    @Test
    fun theRecordingServiceIsPrivateAndTypedLocation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = context.packageManager.getServiceInfo(ComponentName(context, RecordingService::class.java), 0)
        assertFalse(info.exported)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION, info.foregroundServiceType)
    }

    @Test
    fun recordingCodeHasNoBackgroundSchedulersOrLogging() {
        val root = sourceRoot()
        val sources = listOf(File(root, "recording"), File(root, "ui/recording"))
            .flatMap { dir -> dir.walkTopDown().filter { it.extension == "kt" }.toList() }
        assertTrue(sources.size >= 10)
        val forbidden = listOf(
            "WorkManager", "AlarmManager", "JobScheduler", "ACCESS_BACKGROUND_LOCATION", "android.util.Log",
            "println(", "WakeLock", "requestIgnoreBatteryOptimizations", "FusedLocationProvider", "insertRecords",
        )
        for (file in sources) {
            val text = file.readText()
            for (token in forbidden) assertFalse("${file.name} must not reference $token", text.contains(token))
        }
    }

    private fun sourceRoot(): File {
        val repo = System.getProperty("runnote.repoRoot")
        if (!repo.isNullOrBlank()) {
            File(repo, "android-native/app/src/main/java/com/tingchieh/runnote").takeIf { it.isDirectory }?.let { return it }
        }
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            File(dir, "src/main/java/com/tingchieh/runnote").takeIf { it.isDirectory }?.let { return it }
            File(dir, "app/src/main/java/com/tingchieh/runnote").takeIf { it.isDirectory }?.let { return it }
            dir = dir.parentFile ?: return@repeat
        }
        error("android-native sources not found")
    }
}
