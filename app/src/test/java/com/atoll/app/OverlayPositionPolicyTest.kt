package com.atoll.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayPositionPolicyTest {
    @Test fun keepsPositionInsideAvailableBounds() {
        assertEquals(0, OverlayPositionPolicy.clamp(-20, 300))
        assertEquals(120, OverlayPositionPolicy.clamp(120, 300))
        assertEquals(300, OverlayPositionPolicy.clamp(450, 300))
    }

    @Test fun handlesViewsLargerThanAvailableArea() {
        assertEquals(0, OverlayPositionPolicy.clamp(80, -1))
        assertEquals(0, OverlayPositionPolicy.clamp(80, 0))
    }

    @Test fun handlesExtremeCoordinatesWithoutOverflow() {
        assertEquals(0, OverlayPositionPolicy.clamp(Int.MIN_VALUE, Int.MAX_VALUE))
        assertEquals(Int.MAX_VALUE, OverlayPositionPolicy.clamp(Int.MAX_VALUE, Int.MAX_VALUE))
    }
}
