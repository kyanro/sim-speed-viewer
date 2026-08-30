package com.kyanro.sim_speed_viewer.monitoring

import com.kyanro.sim_speed_viewer.data.model.SpeedSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SpeedStateStore {
    private val mutableState = MutableStateFlow(SpeedSnapshot())
    val state: StateFlow<SpeedSnapshot> = mutableState.asStateFlow()

    fun update(snapshot: SpeedSnapshot) {
        mutableState.value = snapshot
    }
}
