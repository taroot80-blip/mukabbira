package com.almaateeq.mukabbira

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.view.WindowManager
import java.nio.ByteBuffer

/**
 * يصوّر الشاشة باستمرار عبر MediaProjection، ويحتفظ بآخر إطار فقط،
 * ولا يحوّله إلى صورة إلا عند الطلب، فيبقى خفيفًا.
 */
class ScreenGrabber(private val ctx: Context, private val projection: MediaProjection) {

    private val thread = HandlerThread("mukabbira-grab").apply { start() }
    private val handler = Handler(thread.looper)
    private val lock = Any()

    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var latest: Image? = null
    private var bitmap: Bitmap? = null
    private var temp: ByteBuffer? = null

    @Volatile var frameCount = 0L
        private set
    @Volatile var validW = 0
        private set
    @Volatile var validH = 0
        private set

    fun start() {
        val m = metrics()
        val r = newReader(m[0], m[1])
        reader = r
        display = projection.createVirtualDisplay(
            "mukabbira", m[0], m[1], m[2],
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            r.surface, null, handler
        )
    }

    /** عند تدوير الشاشة */
    fun resize() {
        val vd = display ?: return
        val m = metrics()
        val old = reader
        val r = newReader(m[0], m[1])
        reader = r
        vd.resize(m[0], m[1], m[2])
        vd.surface = r.surface
        synchronized(lock) {
            latest?.close()
            latest = null
        }
        old?.close()
    }

    private fun newReader(w: Int, h: Int): ImageReader {
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        r.setOnImageAvailableListener({ rd ->
            val img = try { rd.acquireLatestImage() } catch (e: Exception) { null }
            if (img != null) {
                synchronized(lock) {
                    latest?.close()
                    latest = img
                    frameCount++
                }
            }
        }, handler)
        return r
    }

    /** يحوّل آخر إطار إلى صورة (تُعاد الصورة نفسها في كل مرة لتوفير الذاكرة) */
    fun snapshot(): Bitmap? {
        synchronized(lock) {
            val img = latest ?: return bitmap
            try {
                val plane = img.planes[0]
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val bw = rowStride / pixelStride
                val h = img.height
                var b = bitmap
                if (b == null || b.width != bw || b.height != h) {
                    b = Bitmap.createBitmap(bw, h, Bitmap.Config.ARGB_8888)
                    bitmap = b
                }
                val src = plane.buffer
                src.rewind()
                val need = b.byteCount
                if (src.remaining() >= need) {
                    b.copyPixelsFromBuffer(src)
                } else {
                    var t = temp
                    if (t == null || t.capacity() < need) {
                        t = ByteBuffer.allocateDirect(need)
                        temp = t
                    }
                    t!!.clear()
                    t.put(src)
                    while (t.position() < need) t.put(0)
                    t.rewind()
                    b.copyPixelsFromBuffer(t)
                }
                validW = img.width
                validH = h
                return b
            } catch (e: Exception) {
                return bitmap
            }
        }
    }

    fun stop() {
        try { display?.release() } catch (_: Exception) {}
        display = null
        synchronized(lock) {
            latest?.close()
            latest = null
        }
        try { reader?.close() } catch (_: Exception) {}
        reader = null
        thread.quitSafely()
    }

    private fun metrics(): IntArray {
        val wm = ctx.getSystemService(WindowManager::class.java)
        val dpi = ctx.resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            intArrayOf(b.width(), b.height(), dpi)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            intArrayOf(dm.widthPixels, dm.heightPixels, dm.densityDpi)
        }
    }
}
