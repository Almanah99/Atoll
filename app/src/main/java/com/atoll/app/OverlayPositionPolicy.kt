package com.atoll.app

internal object OverlayPositionPolicy {
    fun clamp(value: Int, maximum: Int): Int =
        value.coerceIn(0, maximum.coerceAtLeast(0))
}
