package com.pardeepshyoran.vimusic.utils

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

const val DEFAULT_AUTO_PIP_ON_LEAVE = true
const val ACTION_SCREEN_LOCK_SUPPRESS_PIP = "com.pardeepshyoran.vimusic.action.SUPPRESS_PIP"

data class PipEligibilityInput(
    val supportsPip: Boolean,
    val autoPipOnLeave: Boolean,
    val hasMediaItem: Boolean,
    val shouldBePlaying: Boolean,
    val isScreenInteractive: Boolean,
    val isKeyguardLocked: Boolean,
    val isLockscreenPlayerActive: Boolean,
    val isLockscreenLaunchPending: Boolean,
)

fun shouldAutoEnterPip(input: PipEligibilityInput): Boolean =
    input.supportsPip &&
        input.autoPipOnLeave &&
        input.hasMediaItem &&
        input.shouldBePlaying &&
        input.isScreenInteractive &&
        !input.isKeyguardLocked &&
        !input.isLockscreenPlayerActive &&
        !input.isLockscreenLaunchPending

fun shouldShowPipContent(
    isDeviceLocked: Boolean,
    isLockscreenPlayerActive: Boolean,
): Boolean = !isDeviceLocked && !isLockscreenPlayerActive

object PipLockscreenCoordinator {
    private val _isLockscreenPlayerActive = MutableStateFlow(false)
    val isLockscreenPlayerActive: StateFlow<Boolean> = _isLockscreenPlayerActive.asStateFlow()

    private val _isLockscreenLaunchPending = MutableStateFlow(false)
    val isLockscreenLaunchPending: StateFlow<Boolean> = _isLockscreenLaunchPending.asStateFlow()

    private val _lockStateRevision = MutableStateFlow(0L)
    val lockStateRevision: StateFlow<Long> = _lockStateRevision.asStateFlow()

    fun markLockscreenLaunchPending() {
        _isLockscreenLaunchPending.value = true
        notifyLockStateChanged()
    }

    fun clearLockscreenLaunchPending() {
        if (_isLockscreenLaunchPending.value) {
            _isLockscreenLaunchPending.value = false
            notifyLockStateChanged()
        }
    }

    fun setLockscreenPlayerActive(active: Boolean) {
        var changed = false
        if (_isLockscreenPlayerActive.value != active) {
            _isLockscreenPlayerActive.value = active
            changed = true
        }
        if (active && _isLockscreenLaunchPending.value) {
            _isLockscreenLaunchPending.value = false
            changed = true
        }
        if (changed) {
            notifyLockStateChanged()
        }
    }

    fun notifyLockStateChanged() {
        _lockStateRevision.value = _lockStateRevision.value + 1L
    }

    fun resetForTest() {
        _isLockscreenPlayerActive.value = false
        _isLockscreenLaunchPending.value = false
        _lockStateRevision.value = 0L
    }
}
