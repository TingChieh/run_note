package com.tingchieh.runnote.ui.companion

import com.tingchieh.runnote.sync.ActivitySync
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/** What the shell needs to keep the offline cache fresh while the app is in the foreground. */
class OfflineSupport(
    val sync: ActivitySync,
    val servingCache: StateFlow<Boolean>,
    val networkAvailable: Flow<Unit> = emptyFlow(),
)
