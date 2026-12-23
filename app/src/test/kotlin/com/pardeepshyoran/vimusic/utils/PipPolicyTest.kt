package com.pardeepshyoran.vimusic.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PipPolicyTest {

    private val eligibleInput = PipEligibilityInput(
        supportsPip = true,
        autoPipOnLeave = true,
        hasMediaItem = true,
        shouldBePlaying = true,
        isScreenInteractive = true,
        isKeyguardLocked = false,
        isLockscreenPlayerActive = false,
        isLockscreenLaunchPending = false,
    )

    @Before
    fun setUp() {
        PipLockscreenCoordinator.resetForTest()
    }

    @Test
    fun `default auto-PiP preference is enabled`() {
        assertTrue(DEFAULT_AUTO_PIP_ON_LEAVE)
    }

    @Test
    fun `shouldAutoEnterPip returns true only when all conditions allow it`() {
        assertTrue(shouldAutoEnterPip(eligibleInput))
    }

    @Test
    fun `shouldAutoEnterPip denies when screen off, locked, or lockscreen active or pending`() {
        assertFalse(shouldAutoEnterPip(eligibleInput.copy(isScreenInteractive = false)))
        assertFalse(shouldAutoEnterPip(eligibleInput.copy(isKeyguardLocked = true)))
        assertFalse(shouldAutoEnterPip(eligibleInput.copy(isLockscreenPlayerActive = true)))
        assertFalse(shouldAutoEnterPip(eligibleInput.copy(isLockscreenLaunchPending = true)))
    }

    @Test
    fun `shouldAutoEnterPip denies when unsupported, disabled, empty queue, or paused`() {
        assertFalse(shouldAutoEnterPip(eligibleInput.copy(supportsPip = false)))
        assertFalse(shouldAutoEnterPip(eligibleInput.copy(autoPipOnLeave = false)))
        assertFalse(shouldAutoEnterPip(eligibleInput.copy(hasMediaItem = false)))
        assertFalse(shouldAutoEnterPip(eligibleInput.copy(shouldBePlaying = false)))
    }

    @Test
    fun `shouldShowPipContent hides PiP content when locked or lockscreen player active`() {
        assertTrue(shouldShowPipContent(isDeviceLocked = false, isLockscreenPlayerActive = false))
        assertFalse(shouldShowPipContent(isDeviceLocked = true, isLockscreenPlayerActive = false))
        assertFalse(shouldShowPipContent(isDeviceLocked = false, isLockscreenPlayerActive = true))
        assertFalse(shouldShowPipContent(isDeviceLocked = true, isLockscreenPlayerActive = true))
    }

    @Test
    fun `PipLockscreenCoordinator clears pending flag when lockscreen becomes active`() {
        assertFalse(PipLockscreenCoordinator.isLockscreenLaunchPending.value)
        assertFalse(PipLockscreenCoordinator.isLockscreenPlayerActive.value)

        PipLockscreenCoordinator.markLockscreenLaunchPending()
        assertTrue(PipLockscreenCoordinator.isLockscreenLaunchPending.value)
        assertEquals(1L, PipLockscreenCoordinator.lockStateRevision.value)

        PipLockscreenCoordinator.setLockscreenPlayerActive(true)
        assertTrue(PipLockscreenCoordinator.isLockscreenPlayerActive.value)
        assertFalse(PipLockscreenCoordinator.isLockscreenLaunchPending.value)
        assertEquals(2L, PipLockscreenCoordinator.lockStateRevision.value)

        PipLockscreenCoordinator.setLockscreenPlayerActive(false)
        assertFalse(PipLockscreenCoordinator.isLockscreenPlayerActive.value)
        assertEquals(3L, PipLockscreenCoordinator.lockStateRevision.value)
    }

    @Test
    fun `PipLockscreenCoordinator clearLockscreenLaunchPending resets failed launch`() {
        PipLockscreenCoordinator.markLockscreenLaunchPending()
        assertTrue(PipLockscreenCoordinator.isLockscreenLaunchPending.value)
        PipLockscreenCoordinator.clearLockscreenLaunchPending()
        assertFalse(PipLockscreenCoordinator.isLockscreenLaunchPending.value)
    }
}
