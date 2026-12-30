package com.almaateeq.mukabbira

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.roundToInt

class MagnifierService : Service() {

    companion object {
        const val ACTION_START = "com.almaateeq.mukabbira.START"
        const val ACTION_STOP = "com.almaateeq.mukabbira.STOP"
        const val ACTION_APPLY = "com.almaateeq.mukabbira.APPLY"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        private const val CHANNEL = "mukabbira"
        private const val NOTIF_ID = 7

        @Volatile var running = false
            private set
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs
    private val main = Handler(Looper.getMainLooper())

    private var projection: MediaProjection? = null
    private var grabber: ScreenGrabber? = null
    private var touchLayer: TouchLayerView? = null
    private var touchLayerOn = false
    private var pad: PadView? = null
    private var floatLens: FloatingLensView? = null
    private var bubble: ControlBubble? = null

    var touchPaused = false
        private set

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = Prefs(this)
        Ui.setup(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAll()
                return START_NOT_STICKY
            }
            ACTION_APPLY -> {
                if (projection != null) { refreshLook(); showOverlays() } else stopSelf()
                return START_NOT_STICKY
            }
        }

        startAsForeground()

        if (projection == null) {
            val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
            val data = intent?.let { dataExtra(it) }
            if (data == null) {
                stopAll()
                return START_NOT_STICKY
            }
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val p = try { mpm.getMediaProjection(code, data) } catch (e: Exception) { null }
            if (p == null) {
                stopAll()
                return START_NOT_STICKY
            }
            p.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    main.post { stopAll() }
                }
            }, main)
            projection = p
            try {
                grabber = ScreenGrabber(this, p).also { it.start() }
            } catch (e: Exception) {
                stopAll()
                return START_NOT_STICKY
            }
        }

        running = true
        showOverlays()
        return START_NOT_STICKY
    }

    private fun dataExtra(i: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) {
            i.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            i.getParcelableExtra<Intent>(EXTRA_DATA)
        }

    private var bubbleDay = false
    private var bubbleEn = false

    /** إن تغيّرت الإضاءة أو اللغة والمكبّرة تعمل: تُبنى قائمة الزر العائم والإشعار من جديد */
    private fun refreshLook() {
        Ui.setup(this)
        if (bubble != null && (bubbleDay != Ui.day || bubbleEn != L.en)) {
            bubble?.detach()
            bubble = null
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
        }
    }

    private fun startAsForeground() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun buildNotification(): Notification {
        // إعادة إنشاء القناة نفسها تحدّث اسمها فقط
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, L.t("المكبّرة", "Al-Mukabbira"), NotificationManager.IMPORTANCE_LOW)
        )
        val stopPi = PendingIntent.getService(
            this, 1,
            Intent(this, MagnifierService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openPi = PendingIntent.getActivity(
            this, 2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_lens)
            .setContentTitle(L.t("المكبّرة تعمل", "The magnifier is on"))
            .setContentText(L.t("اضغط «إيقاف» لإغلاقها", "Tap Stop to close it"))
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_lens), L.t("إيقاف", "Stop"), stopPi
                ).build()
            )
            .build()
    }

    private fun overlayParams(w: Int, h: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
        }

    /** يعرض نافذة الوضع المختار، ثم الزر العائم فوقها */
    private fun showOverlays() {
        removeModeWindows()
        bubble?.detach()

        if (prefs.mode == Mode.TOUCH) {
            if (!touchPaused) addTouchLayer()
        } else {
            addFloatLens()
        }

        val b = bubble ?: ControlBubble(this, wm, prefs).also {
            bubble = it
            bubbleDay = Ui.day
            bubbleEn = L.en
        }
        b.attach()
        b.refresh()
    }

    /** وضع اللمس: مقبض صغير فقط، والشاشة تبقى حرة */
    private fun addTouchLayer() {
        val v = PadView(this, wm,
            onBegin = { x, y -> showLensLayer()?.begin(x, y) },
            onMove = { x, y -> touchLayer?.moveTo(x, y) },
            onEnd = {
                touchLayer?.let { layer ->
                    layer.end { if (!layer.active) hideLensLayer() }
                }
            }
        )
        val size = (68 * resources.displayMetrics.density).toInt()
        val p = overlayParams(size, size)
        val dm = resources.displayMetrics
        p.x = (dm.widthPixels * 0.12f).toInt()
        p.y = (dm.heightPixels * 0.62f).toInt()
        v.lp = p
        try {
            wm.addView(v, p)
            pad = v
        } catch (_: Exception) {}
    }

    /** طبقة عرض المكبّرة لا تستقبل اللمس، وتُضاف أثناء السحب فقط */
    private fun showLensLayer(): TouchLayerView? {
        val v = touchLayer ?: TouchLayerView(this, prefs) { grabber }.also { touchLayer = it }
        if (!touchLayerOn) {
            val p = overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            p.flags = p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            try {
                wm.addView(v, p)
                touchLayerOn = true
            } catch (_: Exception) {
                return null
            }
        }
        return v
    }

    private fun hideLensLayer() {
        val v = touchLayer ?: return
        if (touchLayerOn) safeRemove(v)
        touchLayerOn = false
    }

    private fun addFloatLens() {
        val v = FloatingLensView(this, prefs, wm) { grabber }
        val w = v.windowW()
        val h = v.windowH()
        val p = overlayParams(w, h)
        val dm = resources.displayMetrics
        p.x = if (prefs.lensX != Int.MIN_VALUE) prefs.lensX else (dm.widthPixels - w) / 2
        p.y = if (prefs.lensY != Int.MIN_VALUE) prefs.lensY else (dm.heightPixels / 3) - h / 2
        v.lp = p
        v.clamp(p)
        try {
            wm.addView(v, p)
            floatLens = v
        } catch (_: Exception) {}
    }

    private fun removeModeWindows() {
        hideLensLayer()
        pad?.let { safeRemove(it) }
        pad = null
        floatLens?.let { safeRemove(it) }
        floatLens = null
    }

    private fun safeRemove(v: View) {
        try { wm.removeViewImmediate(v) } catch (_: Exception) {}
    }

    // ===== أوامر القائمة العائمة =====

    fun toggleMode() {
        prefs.mode = if (prefs.mode == Mode.TOUCH) Mode.FLOAT else Mode.TOUCH
        touchPaused = false
        showOverlays()
    }

    fun cycleShape() {
        val all = Shape.values()
        prefs.shape = all[(prefs.shape.ordinal + 1) % all.size]
        applyLook()
    }

    fun changeZoom(step: Float) {
        val z = ((prefs.zoom + step) * 2f).roundToInt() / 2f
        prefs.zoom = z
        applyLook()
    }

    fun toggleTouchPause() {
        touchPaused = !touchPaused
        showOverlays()
    }

    fun stopAll() {
        stopForegroundCompat()
        stopSelf()
    }

    private fun applyLook() {
        touchLayer?.invalidate()
        floatLens?.applySize()
        bubble?.refresh()
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        try { grabber?.resize() } catch (_: Exception) {}
        if (projection != null) {
            refreshLook()
            if (bubble == null) showOverlays()
        }
        floatLens?.let { v -> v.lp?.let { p -> v.clamp(p); try { wm.updateViewLayout(v, p) } catch (_: Exception) {} } }
    }

    override fun onDestroy() {
        running = false
        removeModeWindows()
        bubble?.detach()
        bubble = null
        grabber?.stop()
        grabber = null
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        super.onDestroy()
    }
}
