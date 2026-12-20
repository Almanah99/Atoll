package com.atoll.app

internal object NotificationPermissionPolicy {
    fun shouldRequest(sdkInt: Int, permissionGranted: Boolean): Boolean =
        sdkInt >= 33 && !permissionGranted
}
