package com.tingchieh.runnote.health

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ExerciseSessionRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthConnectMappingTest {
    @Test
    fun sdkStatusMapsToTheThreeUiStates() {
        assertEquals(HealthAvailability.AVAILABLE, HealthConnectDataSource.availabilityFromSdkStatus(HealthConnectClient.SDK_AVAILABLE))
        assertEquals(
            HealthAvailability.PROVIDER_UPDATE_REQUIRED,
            HealthConnectDataSource.availabilityFromSdkStatus(HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED),
        )
        assertEquals(HealthAvailability.UNSUPPORTED, HealthConnectDataSource.availabilityFromSdkStatus(HealthConnectClient.SDK_UNAVAILABLE))
    }

    @Test
    fun exerciseTypesAreLabelledWithoutReadingRoutes() {
        assertEquals(ExerciseKind.RUNNING, HealthConnectDataSource.exerciseKind(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING))
        assertEquals(ExerciseKind.TREADMILL, HealthConnectDataSource.exerciseKind(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL))
        assertEquals(ExerciseKind.OTHER, HealthConnectDataSource.exerciseKind(ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL))
    }
}
