package com.atoll.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPermissionPolicyTest {
    @Test
    fun requestsPermissionOnlyOnAndroid13OrNewerWhenMissing() {
        assertFalse(NotificationPermissionPolicy.shouldRequest(32, false))
        assertTrue(NotificationPermissionPolicy.shouldRequest(33, false))
        assertTrue(NotificationPermissionPolicy.shouldRequest(35, false))
        assertFalse(NotificationPermissionPolicy.shouldRequest(35, true))
    }
}
