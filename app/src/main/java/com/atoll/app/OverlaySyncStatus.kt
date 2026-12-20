package com.atoll.app

internal object OverlaySyncStatus {
    fun label(purchaseCount: Int, fromCache: Boolean, hasPendingWrites: Boolean): String =
        when {
            hasPendingWrites -> "Atoll • сохранение…"
            fromCache -> "Atoll • нет сети"
            else -> "Atoll • покупок: $purchaseCount"
        }
}
