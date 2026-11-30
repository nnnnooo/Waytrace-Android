package com.waytrace.android.location

import com.waytrace.android.core.TrackActivity
import com.waytrace.android.core.TrackingMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 记录状态快照，UI 只读这里 */
data class TrackingStatus(
    val enabled: Boolean = false,
    val activity: TrackActivity = TrackActivity.OFF,
    val mode: TrackingMode = TrackingMode.BALANCED,
    val accuracy: Float = -1f,
    val speed: Float = 0f,
    val lastFixAt: Long = 0L,
    val pendingPoints: Int = 0,
    val pausedUntil: Long = 0L,
    val isPrecise: Boolean = true,
    val hasBackgroundPermission: Boolean = false,
    val lastError: String = ""
)

object TrackingHub {

    private val _status = MutableStateFlow(TrackingStatus())
    val status: StateFlow<TrackingStatus> = _status.asStateFlow()

    fun update(block: (TrackingStatus) -> TrackingStatus) {
        _status.value = block(_status.value)
    }

    fun setEnabled(enabled: Boolean) = update { it.copy(enabled = enabled) }

    fun setActivity(activity: TrackActivity) = update { it.copy(activity = activity) }

    fun setMode(mode: TrackingMode) = update { it.copy(mode = mode) }

    fun onFix(accuracy: Float, speed: Float) = update {
        it.copy(accuracy = accuracy, speed = speed, lastFixAt = System.currentTimeMillis())
    }

    fun setPending(count: Int) = update { it.copy(pendingPoints = count) }

    fun setPaused(until: Long) = update { it.copy(pausedUntil = until) }

    fun setPermissions(precise: Boolean, background: Boolean) = update {
        it.copy(isPrecise = precise, hasBackgroundPermission = background)
    }

    fun setLastError(message: String) = update { it.copy(lastError = message) }

    fun reset() = update {
        it.copy(
            enabled = false,
            activity = TrackActivity.OFF,
            accuracy = -1f,
            speed = 0f,
            pendingPoints = 0,
            pausedUntil = 0L,
            lastError = ""
        )
    }
}
