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

    @Test
    fun `isLockscreenLaunchPendingActive enforces TTL and clock bounds`() {
        assertFalse(isLockscreenLaunchPendingActive(pending = false, markedAtMs = 1_000L, nowMs = 1_000L))
        assertTrue(isLockscreenLaunchPendingActive(pending = true, markedAtMs = 1_000L, nowMs = 1_000L))
        assertTrue(
            isLockscreenLaunchPendingActive(
                pending = true,
                markedAtMs = 1_000L,
                nowMs = 1_000L + LOCKSCREEN_LAUNCH_PENDING_TTL_MS - 1L
            )
        )
        assertFalse(
            isLockscreenLaunchPendingActive(
                pending = true,
                markedAtMs = 1_000L,
                nowMs = 1_000L + LOCKSCREEN_LAUNCH_PENDING_TTL_MS
            )
        )
        assertFalse(isLockscreenLaunchPendingActive(pending = true, markedAtMs = 1_000L, nowMs = 999L))
    }

    @Test
    fun `PipLockscreenCoordinator clearLockscreenLaunchPendingIfExpired keeps fresh and clears expired`() {
        PipLockscreenCoordinator.markLockscreenLaunchPending(nowMs = 5_000L)
        assertTrue(PipLockscreenCoordinator.isLockscreenLaunchPending.value)
        assertEquals(1L, PipLockscreenCoordinator.lockStateRevision.value)

        // Fresh pending flag remains active without bumping revision.
        assertFalse(PipLockscreenCoordinator.clearLockscreenLaunchPendingIfExpired(nowMs = 14_999L))
        assertTrue(PipLockscreenCoordinator.isLockscreenLaunchPending.value)
        assertEquals(1L, PipLockscreenCoordinator.lockStateRevision.value)

        // Expired pending flag clears and bumps revision.
        assertTrue(PipLockscreenCoordinator.clearLockscreenLaunchPendingIfExpired(nowMs = 15_000L))
        assertFalse(PipLockscreenCoordinator.isLockscreenLaunchPending.value)
        assertEquals(2L, PipLockscreenCoordinator.lockStateRevision.value)

        // Subsequent checks are no-ops.
        assertFalse(PipLockscreenCoordinator.clearLockscreenLaunchPendingIfExpired(nowMs = 20_000L))
        assertEquals(2L, PipLockscreenCoordinator.lockStateRevision.value)
    }

    @Test
    fun `PipLockscreenCoordinator setLockscreenPlayerActive clears pending timestamp and resetForTest clears all`() {
        PipLockscreenCoordinator.markLockscreenLaunchPending(nowMs = 1_000L)
        PipLockscreenCoordinator.setLockscreenPlayerActive(true)
        assertTrue(PipLockscreenCoordinator.isLockscreenPlayerActive.value)
        assertFalse(PipLockscreenCoordinator.isLockscreenLaunchPending.value)
        val revAfterActive = PipLockscreenCoordinator.lockStateRevision.value

        assertFalse(PipLockscreenCoordinator.clearLockscreenLaunchPendingIfExpired(nowMs = 99_999L))
        assertEquals(revAfterActive, PipLockscreenCoordinator.lockStateRevision.value)

        PipLockscreenCoordinator.markLockscreenLaunchPending(nowMs = 2_000L)
        PipLockscreenCoordinator.resetForTest()
        assertFalse(PipLockscreenCoordinator.isLockscreenPlayerActive.value)
        assertFalse(PipLockscreenCoordinator.isLockscreenLaunchPending.value)
        assertEquals(0L, PipLockscreenCoordinator.lockStateRevision.value)
        assertFalse(PipLockscreenCoordinator.clearLockscreenLaunchPendingIfExpired(nowMs = 99_999L))
    }
}
