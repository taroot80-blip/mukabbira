package com.almaateeq.mukabbira

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.hypot

private fun ringAnimator(onTick: (Float) -> Unit): ValueAnimator =
    ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 3600
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { onTick(it.animatedValue as Float) }
    }

/**
 * وضع اللمس: طبقة شفافة تغطي الشاشة. حين يلمسها الإصبع تظهر المكبّرة
 * فوقه وتتبعه، وحين يُرفع تختفي.
 */
@SuppressLint("ViewConstructor")
class TouchLayerView(
    ctx: Context,
    private val prefs: Prefs,
    private val grab: () -> ScreenGrabber?
) : View(ctx) {

    private val d = resources.displayMetrics.density
    private val renderer = LensRenderer(d)
    private val lensRect = RectF()
    private val loc = IntArray(2)
    private var snap: Bitmap? = null
    private var fx = 0f
    private var fy = 0f
    private var down = false
    private var appear = 0f
    private var phase = 0f
    private var appearAnim: ValueAnimator? = null
    private val ring = ringAnimator { phase = it; if (appear > 0f) invalidate() }

    private val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * d
        color = Ui.withAlpha(Ui.GOLD, 200)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ring.start()
    }

    override fun onDetachedFromWindow() {
        ring.cancel()
        appearAnim?.cancel()
        super.onDetachedFromWindow()
    }

    private fun animateAppear(to: Float) {
        appearAnim?.cancel()
        appearAnim = ValueAnimator.ofFloat(appear, to).apply {
            duration = if (to > 0f) 240 else 150
            interpolator = if (to > 0f) OvershootInterpolator(2.2f) else LinearInterpolator()
            addUpdateListener { appear = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // إن كانت المكبّرة ما زالت تختفي فالصورة السابقة أنظف من إطار يحتويها
                if (appear <= 0.01f || snap == null) snap = grab()?.snapshot()
                fx = e.rawX
                fy = e.rawY
                down = true
                animateAppear(1f)
            }
            MotionEvent.ACTION_MOVE -> {
                if (down) {
                    fx = e.rawX
                    fy = e.rawY
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                down = false
                animateAppear(0f)
            }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        if (appear <= 0.001f) return
        getLocationOnScreen(loc)
        val s = LensGeo.size(prefs.shape, prefs.sizeDp * d)
        val gap = 52f * d
        val screenW = width + loc[0]
        var lcx = fx
        var lcy = fy - s[1] / 2f - gap
        if (lcy - s[1] / 2f < 6f * d + loc[1]) lcy = fy + s[1] / 2f + gap
        val minX = s[0] / 2f + 4f * d
        val maxX = screenW - s[0] / 2f - 4f * d
        lcx = if (minX < maxX) lcx.coerceIn(minX, maxX) else screenW / 2f

        val vx = lcx - loc[0]
        val vy = lcy - loc[1]
        val g = grab()

        c.save()
        c.scale(appear, appear, vx, vy)
        lensRect.set(vx - s[0] / 2f, vy - s[1] / 2f, vx + s[0] / 2f, vy + s[1] / 2f)
        renderer.draw(
            c, lensRect, prefs.shape, snap, g?.validW ?: 0, g?.validH ?: 0,
            fx, fy, prefs.zoom, phase
        )
        c.restore()

        marker.alpha = (200 * appear.coerceIn(0f, 1f)).toInt()
        c.drawCircle(fx - loc[0], fy - loc[1], 16f * d, marker)
    }
}

/**
 * الوضع العائم: نافذة صغيرة فوق التطبيقات بشكل المكبّرة، تُسحب إلى أي اتجاه.
 * عند لمسها تختفي لحظة لتصوّر ما تحتها ثم تعود مكبِّرة له.
 */
@SuppressLint("ViewConstructor")
class FloatingLensView(
    ctx: Context,
    private val prefs: Prefs,
    private val wm: WindowManager,
    private val grab: () -> ScreenGrabber?
) : View(ctx) {

    private val d = resources.displayMetrics.density
    private val renderer = LensRenderer(d)
    private val pad = 22f * d
    private val lensRect = RectF()
    private val loc = IntArray(2)
    private var snap: Bitmap? = null
    private var phase = 0f
    private val ring = ringAnimator { phase = it; invalidate() }

    var lp: WindowManager.LayoutParams? = null
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var moved = false
    private var pending: Runnable? = null

    fun lensSize(): FloatArray = LensGeo.size(prefs.shape, prefs.sizeDp * d)
    fun windowW(): Int = (lensSize()[0] + pad * 2f).toInt()
    fun windowH(): Int = (lensSize()[1] + pad * 2f).toInt()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ring.start()
        alpha = 0f
        postDelayed({ refresh() }, 120)
    }

    override fun onDetachedFromWindow() {
        ring.cancel()
        pending?.let { removeCallbacks(it) }
        super.onDetachedFromWindow()
    }

    /** يخفي المكبّرة لحظة، ثم يلتقط ما تحتها ويعيدها */
    fun refresh() {
        val g = grab() ?: run { alpha = 1f; return }
        pending?.let { removeCallbacks(it) }
        alpha = 0f
        val start = SystemClock.uptimeMillis()
        val count = g.frameCount
        val r = object : Runnable {
            override fun run() {
                val el = SystemClock.uptimeMillis() - start
                if ((el >= 70 && g.frameCount > count) || el >= 240) {
                    snap = g.snapshot()
                    pending = null
                    scaleX = 0.9f
                    scaleY = 0.9f
                    alpha = 1f
                    animate().scaleX(1f).scaleY(1f).setDuration(240)
                        .setInterpolator(OvershootInterpolator(2.4f)).start()
                    invalidate()
                } else {
                    postDelayed(this, 16)
                }
            }
        }
        pending = r
        postDelayed(r, 34)
    }

    /** بعد تغيير الشكل أو الحجم: تتغير النافذة ويبقى مركزها مكانه */
    fun applySize() {
        val p = lp ?: return
        val nw = windowW()
        val nh = windowH()
        p.x += (p.width - nw) / 2
        p.y += (p.height - nh) / 2
        p.width = nw
        p.height = nh
        clamp(p)
        try { wm.updateViewLayout(this, p) } catch (_: Exception) {}
        invalidate()
    }

    fun clamp(p: WindowManager.LayoutParams) {
        val dm = resources.displayMetrics
        val sw = dm.widthPixels
        val sh = dm.heightPixels + (64 * d).toInt()
        p.x = p.x.coerceIn(-p.width / 2, sw - p.width / 2)
        p.y = p.y.coerceIn(-p.height / 2, sh - p.height / 2)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val p = lp ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                startX = p.x
                startY = p.y
                moved = false
                refresh()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - downX
                val dy = e.rawY - downY
                if (!moved && hypot(dx, dy) > 6f * d) moved = true
                if (moved) {
                    p.x = startX + dx.toInt()
                    p.y = startY + dy.toInt()
                    clamp(p)
                    try { wm.updateViewLayout(this, p) } catch (_: Exception) {}
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                prefs.lensX = p.x
                prefs.lensY = p.y
            }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        val s = lensSize()
        lensRect.set(pad, pad, pad + s[0], pad + s[1])
        getLocationOnScreen(loc)
        val g = grab()
        val cx = loc[0] + lensRect.centerX()
        val cy = loc[1] + lensRect.centerY()
        renderer.draw(
            c, lensRect, prefs.shape, snap, g?.validW ?: 0, g?.validH ?: 0,
            cx, cy, prefs.zoom, phase
        )
    }
}
