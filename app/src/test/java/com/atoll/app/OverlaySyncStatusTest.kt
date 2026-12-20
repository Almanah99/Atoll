package com.atoll.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OverlaySyncStatusTest {
    @Test
    fun showsPendingWritesBeforeOtherStates() {
        assertEquals("Atoll • сохранение…", OverlaySyncStatus.label(3, true, true))
        assertEquals("Atoll • сохранение…", OverlaySyncStatus.label(3, false, true))
    }

    @Test
    fun marksCachedDataAsOffline() {
        assertEquals("Atoll • нет сети", OverlaySyncStatus.label(3, true, false))
    }

    @Test
    fun showsPurchaseCountWhenServerSynced() {
        assertEquals("Atoll • покупок: 0", OverlaySyncStatus.label(0, false, false))
        assertEquals("Atoll • покупок: 12", OverlaySyncStatus.label(12, false, false))
    }
}
