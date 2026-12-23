package com.atoll.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayStartupPolicyTest {
    @Test
    fun serviceRequiresRoomAndOverlayPermission() {
        assertTrue(OverlayStartupPolicy.canStart("ROOM123", true))
        assertFalse(OverlayStartupPolicy.canStart("", true))
        assertFalse(OverlayStartupPolicy.canStart(null, true))
        assertFalse(OverlayStartupPolicy.canStart("   ", true))
        assertFalse(OverlayStartupPolicy.canStart("ROOM123", false))
    }

    @Test
    fun bootRestoreRequiresEnabledFlagRoomAndPermission() {
        assertTrue(OverlayStartupPolicy.shouldRestore(true, "ROOM123", true))
        assertFalse(OverlayStartupPolicy.shouldRestore(false, "ROOM123", true))
        assertFalse(OverlayStartupPolicy.shouldRestore(true, "", true))
        assertFalse(OverlayStartupPolicy.shouldRestore(true, "ROOM123", false))
    }
}
