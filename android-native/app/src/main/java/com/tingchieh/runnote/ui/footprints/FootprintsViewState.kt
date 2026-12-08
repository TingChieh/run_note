package com.tingchieh.runnote.ui.footprints

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tingchieh.runnote.map.BasemapChoice
import com.tingchieh.runnote.map.FootprintCameraState

/**
 * What the user has arranged on the Footprints page. Memory only: the camera centre is derived from
 * private tracks, so it never goes into saved instance state or onto disk.
 */
@Stable
class FootprintsViewState {
    val camera = FootprintCameraState()
    val sheetScroll = ScrollState(initial = 0)
    var sheetExpanded by mutableStateOf(false)
    var notesExpanded by mutableStateOf(false)
    var basemap by mutableStateOf(BasemapChoice.AUTO)
}
