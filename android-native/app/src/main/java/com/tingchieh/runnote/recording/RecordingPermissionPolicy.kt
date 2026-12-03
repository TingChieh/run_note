package com.tingchieh.runnote.recording

import android.Manifest
import android.os.Build

/** Where the location grant stands, and therefore what the pre-run screen offers. */
enum class LocationAccess {
    GRANTED,
    /** Never asked: show the rationale, then the system dialog. */
    NOT_REQUESTED,
    /** Denied once; Android still lets us ask. */
    DENIED_CAN_ASK,
    /** Denied for good ("don't ask again" or twice): only system settings can change it. */
    DENIED_PERMANENTLY,
    /** Approximate only (Android 12+); a track needs precise location. Asking again upgrades it. */
    APPROXIMATE_CAN_ASK,
    APPROXIMATE_SETTINGS,
}

enum class PermissionAction { NONE, REQUEST, OPEN_APP_SETTINGS }

/**
 * Recording asks for exactly: precise location (ACCESS_FINE_LOCATION, with COARSE as Android 12+
 * requires them together) and, on Android 13+, notifications so the foreground-service
 * notification is visible. It never asks for background location: recording only runs inside a
 * foreground service the user started from the screen, which keeps while-in-use access.
 */
object RecordingPermissionPolicy {
    val locationPermissions: Array<String> = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    fun permissionsToRequest(sdkInt: Int = Build.VERSION.SDK_INT, notificationsGranted: Boolean): Array<String> =
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU && !notificationsGranted) {
            locationPermissions + Manifest.permission.POST_NOTIFICATIONS
        } else {
            locationPermissions
        }

    fun locationAccess(
        fineGranted: Boolean,
        coarseGranted: Boolean,
        askedBefore: Boolean,
        shouldShowRationale: Boolean,
    ): LocationAccess = when {
        fineGranted -> LocationAccess.GRANTED
        coarseGranted -> if (shouldShowRationale) LocationAccess.APPROXIMATE_CAN_ASK else LocationAccess.APPROXIMATE_SETTINGS
        !askedBefore -> LocationAccess.NOT_REQUESTED
        shouldShowRationale -> LocationAccess.DENIED_CAN_ASK
        else -> LocationAccess.DENIED_PERMANENTLY
    }

    fun actionFor(access: LocationAccess): PermissionAction = when (access) {
        LocationAccess.GRANTED -> PermissionAction.NONE
        LocationAccess.NOT_REQUESTED, LocationAccess.DENIED_CAN_ASK, LocationAccess.APPROXIMATE_CAN_ASK ->
            PermissionAction.REQUEST
        LocationAccess.DENIED_PERMANENTLY, LocationAccess.APPROXIMATE_SETTINGS -> PermissionAction.OPEN_APP_SETTINGS
    }

    /** Starting needs precise location and location services on; a GPS fix is not required. */
    fun canStart(access: LocationAccess, locationEnabled: Boolean): Boolean =
        access == LocationAccess.GRANTED && locationEnabled
}
