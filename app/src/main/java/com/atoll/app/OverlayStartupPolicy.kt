package com.atoll.app

internal object OverlayStartupPolicy {
    fun canStart(room: String?, overlayPermissionGranted: Boolean): Boolean =
        !room.isNullOrBlank() && overlayPermissionGranted

    fun shouldRestore(overlayEnabled: Boolean, room: String?, overlayPermissionGranted: Boolean): Boolean =
        overlayEnabled && canStart(room, overlayPermissionGranted)
}
