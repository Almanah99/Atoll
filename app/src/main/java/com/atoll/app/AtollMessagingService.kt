package com.atoll.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class AtollMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        val prefs = getSharedPreferences("atoll", Context.MODE_PRIVATE)
        prefs.edit().putString("fcm_token", token).apply()

        // Do not create an anonymous account from the FCM service: it can race
        // with MainActivity sign-in and register this device under a second UID.
        // MainActivity registers the cached token after authentication and room selection.
        FirebaseAuth.getInstance().currentUser?.uid?.let { uid ->
            registerToken(token, uid)
        }
    }

    private fun registerToken(token: String, uid: String) {
        val room = getSharedPreferences("atoll", Context.MODE_PRIVATE)
            .getString("room", null)?.takeIf { it.isNotBlank() } ?: return
        FirebaseFirestore.getInstance()
            .collection("rooms").document(room)
            .collection("members").document(uid)
            .collection("devices").document(token)
            .set(
                mapOf("token" to token, "updatedAt" to System.currentTimeMillis()),
                SetOptions.merge()
            )
    }

    private fun isDuplicateEvent(eventId: String): Boolean {
        val prefs = getSharedPreferences("atoll", Context.MODE_PRIVATE)
        synchronized(this) {
            val recent = prefs.getStringSet("handled_push_events", emptySet())
                ?.toMutableSet() ?: mutableSetOf()
            if (eventId in recent) return true
            recent.add(eventId)
            while (recent.size > 100) recent.remove(recent.first())
            prefs.edit().putStringSet("handled_push_events", recent).apply()
            return false
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val eventId = message.data["eventId"]
        if (!eventId.isNullOrBlank() && isDuplicateEvent(eventId)) return
        val channelId = "atoll_messages"
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Сообщения Atoll", NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(true)
                }
            )
        }
        val roomId = message.data["roomId"].orEmpty()
        val orderId = message.data["orderId"]
        val purchaseId = message.data["purchaseId"]
        val targetId = orderId ?: purchaseId
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("roomId", roomId)
            if (orderId != null) putExtra("orderId", orderId)
            if (purchaseId != null) putExtra("purchaseId", purchaseId)
        }
        val pending = PendingIntent.getActivity(
            this, (targetId ?: roomId).hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = message.data["title"] ?: message.notification?.title ?: "Atoll"
        val body = message.data["body"] ?: message.notification?.body ?: "Новое сообщение"
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setVibrate(longArrayOf(0, 250, 120, 250))
            .setContentIntent(pending)
            .build()
        manager.notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
    }
}
