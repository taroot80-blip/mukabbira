package com.almaateeq.mukabbira

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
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
import kotlin.math.min
import kotlin.math.roundToInt

private fun ringAnimator(onTick: (Float) -> Unit): ValueAnimator =
    ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 3600
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { onTick(it.animatedValue as Float) }
    }

/**
 * طبقة عرض المكبّرة في وضع اللمس: لا تستقبل أي لمسة، فتبقى الشاشة تعمل كالمعتاد.
 * يحرّكها المقبض: begin ثم moveTo ثم end.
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
    var active = false
        private set
    private var appear = 0f
    private var phase = 0f
    private var appearAnim: ValueAnimator? = null
    private val ring = ringAnimator { phase = it; if (appear > 0f) invalidate() }

    private val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * d
        color = Ui.withAlpha(Ui.GOLD, 220)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ring.start()
    }

    override fun onDetachedFromWindow() {
        ring.cancel()
        super.onDetachedFromWindow()
    }

    private fun animateAppear(to: Float, onGone: (() -> Unit)? = null) {
        appearAnim?.cancel()
        appearAnim = ValueAnimator.ofFloat(appear, to).apply {
            duration = if (to > 0f) 240 else 150
            interpolator = if (to > 0f) OvershootInterpolator(2.2f) else LinearInterpolator()
            addUpdateListener { appear = it.animatedValue as Float; invalidate() }
            if (onGone != null) {
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) { onGone() }
                })
            }
            start()
        }
    }

    /** x و y: النقطة المراد تكبيرها على الشاشة */
    fun begin(x: Float, y: Float) {
        // إن كانت المكبّرة ما زالت تختفي فالصورة السابقة أنظف من إطار يحتويها
        if (appear <= 0.01f || snap == null) snap = grab()?.snapshot()
        fx = x
        fy = y
        active = true
        animateAppear(1f)
    }

    fun moveTo(x: Float, y: Float) {
        fx = x
        fy = y
        invalidate()
    }

    fun end(onGone: () -> Unit) {
        active = false
        animateAppear(0f, onGone)
    }

    override fun onDraw(c: Canvas) {
        if (appear <= 0.001f) return
        getLocationOnScreen(loc)
        val s = LensGeo.size(prefs.shape, prefs.sizeDp * d)
        val gap = 26f * d
        val screenW = width + loc[0]
        var lcx = fx
        var lcy = fy - s[1] / 2f - gap
        if (lcy - s[1] / 2f < 6f * d + loc[1]) lcy = fy + s[1] / 2f + gap + 70f * d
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

        marker.alpha = (220 * appear.coerceIn(0f, 1f)).toInt()
        c.drawCircle(fx - loc[0], fy - loc[1], 10f * d, marker)
    }
}

/**
 * مقبض وضع اللمس: تضغطه وتسحبه فتظهر المكبّرة فوقه وتتبعه، وترفع إصبعك فتختفي.
 * يبقى المقبض حيث تركته، وبقية الشاشة حرة للمس العادي.
 */
@SuppressLint("ViewConstructor")
class PadView(
    ctx: Context,
    private val wm: WindowManager,
    private val onBegin: (Float, Float) -> Unit,
    private val onMove: (Float, Float) -> Unit,
    private val onEnd: () -> Unit
) : View(ctx) {
    private val d = resources.displayMetrics.density
    var lp: WindowManager.LayoutParams? = null
    /** المسافة بين مركز الإصبع والنقطة المكبَّرة فوقه */
    private val lift = 62f * d
    private var t = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2200
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE81A120B.toInt() }
    private val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * d
        color = Ui.GOLD
    }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * d
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Ui.GOLD
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.GOLD }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    private fun follow(e: MotionEvent) {
        val p = lp ?: return
        p.x = (e.rawX - p.width / 2f).toInt()
        p.y = (e.rawY - p.height / 2f).toInt()
        try { wm.updateViewLayout(this, p) } catch (_: Exception) {}
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                animate().scaleX(0.9f).scaleY(0.9f).setDuration(110).start()
                onBegin(e.rawX, e.rawY - lift)
            }
            MotionEvent.ACTION_MOVE -> {
                follow(e)
                onMove(e.rawX, e.rawY - lift)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                animate().scaleX(1f).scaleY(1f).setDuration(240)
                    .setInterpolator(OvershootInterpolator(3f)).start()
                onEnd()
            }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = 25f * d
        ringP.alpha = (60 + 80 * (1f - t)).toInt()
        c.drawCircle(cx, cy, r + 2f * d + 6f * d * t, ringP)
        c.drawCircle(cx, cy, r, fill)
        ringP.alpha = 255
        c.drawCircle(cx, cy, r, ringP)
        // سهم إلى الأعلى: المكبّرة تظهر فوق الإصبع
        val a = 6f * d
        val top = cy - 12f * d
        c.drawLine(cx, top, cx - a, top + a, glyph)
        c.drawLine(cx, top, cx + a, top + a, glyph)
        c.drawLine(cx, top, cx, cy + 4f * d, glyph)
        c.drawCircle(cx, cy + 10f * d, 3f * d, dot)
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

    // ===== تغيير الحجم: بمقبض الركن أو بإصبعين =====
    private enum class Gesture { NONE, DRAG, RESIZE, PINCH }
    private var gesture = Gesture.NONE
    private var startSize = 0f
    private var startDist = 1f
    private var centerX = 0f
    private var centerY = 0f
    private val handleR = 14f * d
    private val hc = FloatArray(2)

    /** موضع مقبض تغيير الحجم: على حافة الركن الأيمن السفلي */
    private fun handleCenter(out: FloatArray) {
        val r = lensRect
        val rc = if (prefs.shape == Shape.CIRCLE) min(r.width(), r.height()) / 2f
                 else min(r.width(), r.height()) * 0.2f
        out[0] = r.right - rc + rc * 0.7071f
        out[1] = r.bottom - rc + rc * 0.7071f
    }

    private fun span(e: MotionEvent): Float =
        if (e.pointerCount < 2) 1f else hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)).coerceAtLeast(1f)

    private fun setSize(v: Float) {
        val n = v.roundToInt().coerceIn(Prefs.MIN_SIZE, Prefs.MAX_SIZE)
        if (n != prefs.sizeDp) {
            prefs.sizeDp = n
            applySize()
        }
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
                getLocationOnScreen(loc)
                centerX = loc[0] + width / 2f
                centerY = loc[1] + height / 2f
                handleCenter(hc)
                if (hypot(e.x - hc[0], e.y - hc[1]) <= handleR * 1.9f) {
                    gesture = Gesture.RESIZE
                    startSize = prefs.sizeDp.toFloat()
                    startDist = hypot(e.rawX - centerX, e.rawY - centerY).coerceAtLeast(8f * d)
                    performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                } else {
                    gesture = Gesture.DRAG
                    refresh()
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.pointerCount == 2) {
                    gesture = Gesture.PINCH
                    startSize = prefs.sizeDp.toFloat()
                    startDist = span(e)
                }
            }
            MotionEvent.ACTION_MOVE -> when (gesture) {
                Gesture.DRAG -> {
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
                Gesture.RESIZE -> {
                    val dist = hypot(e.rawX - centerX, e.rawY - centerY)
                    setSize(startSize * dist / startDist)
                }
                Gesture.PINCH -> if (e.pointerCount >= 2) setSize(startSize * span(e) / startDist)
                Gesture.NONE -> {}
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (gesture == Gesture.PINCH) gesture = Gesture.NONE
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                gesture = Gesture.NONE
                prefs.lensX = p.x
                prefs.lensY = p.y
            }
        }
        return true
    }

    private val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.GOLD }
    private val handleGlyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * d
        strokeCap = Paint.Cap.ROUND
        color = Ui.INK
    }

    private fun drawHandle(c: Canvas) {
        handleCenter(hc)
        val x = hc[0]
        val y = hc[1]
        val active = gesture == Gesture.RESIZE || gesture == Gesture.PINCH
        val r = if (active) handleR * 1.15f else handleR
        handleFill.color = Ui.withAlpha(Ui.GOLD, 70)
        c.drawCircle(x, y, r + 4f * d, handleFill)
        handleFill.color = Ui.GOLD
        c.drawCircle(x, y, r, handleFill)
        // سهم مزدوج مائل: اسحبه للتكبير والتصغير
        val k = r * 0.45f
        val a = r * 0.32f
        c.drawLine(x - k, y - k, x + k, y + k, handleGlyph)
        c.drawLine(x + k, y + k, x + k - a, y + k, handleGlyph)
        c.drawLine(x + k, y + k, x + k, y + k - a, handleGlyph)
        c.drawLine(x - k, y - k, x - k + a, y - k, handleGlyph)
        c.drawLine(x - k, y - k, x - k, y - k + a, handleGlyph)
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
        drawHandle(c)
    }
}
