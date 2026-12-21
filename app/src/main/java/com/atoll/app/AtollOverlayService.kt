package com.atoll.app

import android.app.Service
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.os.Build
import androidx.core.app.NotificationCompat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

class AtollOverlayService : Service() {
    companion object {
        const val EXTRA_ROOM = "room"
        private const val PREFS = "atoll"
        private const val KEY_OVERLAY_ENABLED = "overlay_enabled"
        private const val KEY_OVERLAY_X = "overlay_x"
        private const val KEY_OVERLAY_Y = "overlay_y"
    }

    private lateinit var windowManager: WindowManager
    private var overlay: LinearLayout? = null
    private var content: LinearLayout? = null
    private var header: TextView? = null
    private var expanded = false
    private var room = ""
    private var listener: ListenerRegistration? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var purchaseCount = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        room = intent?.getStringExtra(EXTRA_ROOM)
            ?: getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("room", "").orEmpty()
        if (!OverlayStartupPolicy.canStart(room, android.provider.Settings.canDrawOverlays(this))) {
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_OVERLAY_ENABLED, false).apply()
            stopSelf()
            return START_NOT_STICKY
        }
        startAsForegroundService()
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_OVERLAY_ENABLED, true).apply()
        listener?.remove()
        if (!createOverlay()) {
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_OVERLAY_ENABLED, false).apply()
            stopSelf()
            return START_NOT_STICKY
        }
        listener = FirebaseFirestore.getInstance()
            .collection("rooms").document(room).collection("purchases")
            .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    // Keep the last rendered list visible, but make a lost connection explicit.
                    header?.text = "Atoll  •  нет связи"
                } else if (snapshot != null) {
                    val items = snapshot.documents.mapNotNull { doc ->
                        if (doc.getBoolean("deleted") == true) return@mapNotNull null
                        doc.getString("title")?.let { title ->
                            title to (doc.getBoolean("done") ?: false)
                        }
                    }
                    renderPurchases(
                        items,
                        snapshot.metadata.isFromCache,
                        snapshot.metadata.hasPendingWrites()
                    )
                }
            }
        return START_STICKY
    }

    private fun startAsForegroundService() {
        val channelId = "atoll_overlay"
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Плавающий остров Atoll", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openApp = PendingIntent.getActivity(
            this, 20, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Atoll — остров активен")
            .setContentText("Список покупок обновляется в реальном времени")
            .setContentIntent(openApp)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(20, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(20, notification)
        }
    }

    private fun createOverlay(): Boolean {
        // A recreated service always starts collapsed; the first tap must expand it.
        expanded = false
        overlay?.let { runCatching { windowManager.removeView(it) } }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = GradientDrawable().apply {
                setColor(Color.rgb(30, 27, 42))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.rgb(112, 91, 158))
            }
            elevation = dp(10).toFloat()
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "Atoll  •  список покупок"
            contentDescription = "Список покупок Atoll"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(dp(4), dp(5), dp(12), dp(5))
        }
        title.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        header = title
        val close = TextView(this).apply {
            text = "×"
            contentDescription = "Закрыть плавающий остров"
            textSize = 22f
            gravity = Gravity.CENTER
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            setTextColor(Color.rgb(220, 210, 240))
            setPadding(dp(10), 0, dp(4), 0)
            setOnClickListener {
                getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_OVERLAY_ENABLED, false).apply()
                stopSelf()
            }
        }
        top.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(close, LinearLayout.LayoutParams(-2, -2))
        panel.addView(top)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(3), dp(7), dp(3), dp(2))
        }
        panel.addView(content)
        top.setOnTouchListener(DragTouchListener())
        top.setOnClickListener { toggleExpanded() }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_OVERLAY_X, dp(12)).coerceAtLeast(0)
            y = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_OVERLAY_Y, dp(150)).coerceAtLeast(0)
        }
        windowParams = params
        overlay = panel
        return runCatching {
            windowManager.addView(panel, params)
            panel.post { clampOverlayPosition(params, panel) }
            true
        }.getOrElse {
            overlay = null
            windowParams = null
            false
        }
    }

    private fun renderPurchases(
        items: List<Pair<String, Boolean>>,
        fromCache: Boolean,
        hasPendingWrites: Boolean
    ) {
        purchaseCount = items.size
        header?.text = OverlaySyncStatus.label(purchaseCount, fromCache, hasPendingWrites)
        content?.removeAllViews()
        items.take(12).forEach { (name, done) ->
            val row = TextView(this).apply {
                text = (if (done) "✓  " else "•  ") + name
                contentDescription = (if (done) "Куплено: " else "Не куплено: ") + name
                setTextColor(if (done) Color.LTGRAY else Color.WHITE)
                textSize = 13f
                setPadding(dp(5), dp(5), dp(5), dp(5))
                if (done) paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
            }
            content?.addView(row)
        }
        if (items.size > 12) {
            content?.addView(TextView(this).apply {
                text = "И ещё ${items.size - 12}…"
                setTextColor(Color.LTGRAY)
                textSize = 12f
            })
        }
        // A live update can change the expanded panel height; keep the whole window visible.
        if (expanded) {
            overlay?.post {
                val params = windowParams
                val view = overlay
                if (params != null && view != null) clampOverlayPosition(params, view)
            }
        }
    }

    private fun toggleExpanded() {
        expanded = !expanded
        content?.visibility = if (expanded) View.VISIBLE else View.GONE
        overlay?.post { windowParams?.let { params -> overlay?.let { clampOverlayPosition(params, it) } } }
    }

    private fun clampOverlayPosition(params: WindowManager.LayoutParams, view: View) {
        val metrics = resources.displayMetrics
        params.x = OverlayPositionPolicy.clamp(params.x, metrics.widthPixels - view.width)
        params.y = OverlayPositionPolicy.clamp(params.y, metrics.heightPixels - view.height)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private inner class DragTouchListener : View.OnTouchListener {
        private var startX = 0f
        private var startY = 0f
        private var initialX = 0
        private var initialY = 0
        private var moved = false

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            val params = windowParams ?: return false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    initialX = params.x
                    initialY = params.y
                    moved = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - startX).toInt()
                    val dy = (event.rawY - startY).toInt()
                    if (kotlin.math.abs(dx) > dp(5) || kotlin.math.abs(dy) > dp(5)) moved = true
                    if (moved) {
                        params.x = initialX - dx
                        params.y = initialY + dy
                        overlay?.let { view ->
                            params.x = OverlayPositionPolicy.clamp(params.x, resources.displayMetrics.widthPixels - view.width)
                            params.y = OverlayPositionPolicy.clamp(params.y, resources.displayMetrics.heightPixels - view.height)
                            windowManager.updateViewLayout(view, params)
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                            .putInt(KEY_OVERLAY_X, params.x.coerceAtLeast(0))
                            .putInt(KEY_OVERLAY_Y, params.y.coerceAtLeast(0))
                            .apply()
                    } else {
                        view.performClick()
                    }
                    return true
                }
            }
            return true
        }
    }

    override fun onDestroy() {
        listener?.remove()
        listener = null
        overlay?.let { runCatching { windowManager.removeView(it) } }
        overlay = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
