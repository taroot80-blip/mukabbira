package com.almaateeq.mukabbira

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/** الزر العائم الصغير: يُسحب، ونقرة عليه تفتح قائمة التحكم */
class ControlBubble(
    private val svc: MagnifierService,
    private val wm: WindowManager,
    private val prefs: Prefs
) {
    private val ctx: Context = svc
    private val d = ctx.resources.displayMetrics.density
    private fun px(v: Float) = (v * d).toInt()

    private val orb = OrbView(ctx)
    private val menu = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = L.dir
        background = Ui.card(ctx, 18f, Ui.MENU, Ui.withAlpha(Ui.ACCENT, 140), 1f)
        setPadding(px(8f), px(8f), px(8f), px(8f))
        visibility = View.GONE
    }
    private val root = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
    }

    private val btnMode = item { svc.toggleMode() }
    private val btnShape = item { svc.cycleShape() }
    private val zoomLabel = TextView(ctx)
    private val btnPause = item { svc.toggleTouchPause() }
    private val btnClose = item(Ui.RED_TEXT) { svc.stopAll() }

    private val lp = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        val dm = ctx.resources.displayMetrics
        x = dm.widthPixels - px(84f)
        y = (dm.heightPixels * 0.38f).toInt()
        if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private var attached = false
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var moved = false

    init {
        root.addView(orb, LinearLayout.LayoutParams(px(72f), px(72f)))
        root.addView(menu, LinearLayout.LayoutParams(px(212f), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = px(4f)
        })

        menu.addView(btnMode, itemLp())
        menu.addView(btnShape, itemLp())

        val zoomRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = L.dir
            gravity = Gravity.CENTER_VERTICAL
        }
        val plus = item { svc.changeZoom(0.5f) }.apply { text = "+" ; textSize = 22f }
        val minus = item { svc.changeZoom(-0.5f) }.apply { text = "−"; textSize = 22f }
        zoomLabel.apply {
            gravity = Gravity.CENTER
            setTextColor(Ui.ACCENT)
            typeface = Ui.bold(ctx)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        }
        zoomRow.addView(plus, LinearLayout.LayoutParams(px(56f), px(48f)))
        zoomRow.addView(zoomLabel, LinearLayout.LayoutParams(0, px(48f), 1f))
        zoomRow.addView(minus, LinearLayout.LayoutParams(px(56f), px(48f)))
        menu.addView(zoomRow, itemLp())

        menu.addView(btnPause, itemLp())
        menu.addView(btnClose, itemLp())

        orb.setOnTouchListener { _, e -> onOrbTouch(e) }
        refresh()
    }

    private fun itemLp() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48f)).apply {
        topMargin = px(3f)
        bottomMargin = px(3f)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun item(tint: Int = Ui.TEXT, action: () -> Unit): TextView = TextView(ctx).apply {
        gravity = Gravity.CENTER
        setTextColor(tint)
        typeface = Ui.bold(ctx)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        background = Ui.card(ctx, 14f, Ui.MENU_ITEM, Ui.withAlpha(if (tint == Ui.RED_TEXT) Ui.RED_TEXT else Ui.ACCENT, 90), 1f)
        isClickable = true
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(110).start()
                MotionEvent.ACTION_UP -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(220)
                        .setInterpolator(OvershootInterpolator(3f)).start()
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    action()
                }
                MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            }
            true
        }
    }

    fun refresh() {
        val touch = prefs.mode == Mode.TOUCH
        btnMode.text = if (touch) L.t("التبديل إلى العائمة", "Switch to floating") else L.t("التبديل إلى اللمس", "Switch to touch")
        btnShape.text = L.t("الشكل: ", "Shape: ") + prefs.shape.label
        zoomLabel.text = Ui.zoomText(prefs.zoom)
        btnPause.visibility = if (touch) View.VISIBLE else View.GONE
        btnPause.text = if (svc.touchPaused) L.t("إظهار المقبض", "Show handle") else L.t("إخفاء المقبض", "Hide handle")
        btnClose.text = L.t("إغلاق المكبّرة", "Close magnifier")
        orb.paused = touch && svc.touchPaused
        orb.invalidate()
    }

    fun attach() {
        if (attached) return
        try {
            wm.addView(root, lp)
            attached = true
        } catch (_: Exception) {}
    }

    fun detach() {
        if (!attached) return
        try { wm.removeView(root) } catch (_: Exception) {}
        attached = false
    }

    private fun toggleMenu() {
        val open = menu.visibility != View.VISIBLE
        if (open) {
            menu.visibility = View.VISIBLE
            menu.alpha = 0f
            menu.scaleX = 0.92f
            menu.scaleY = 0.92f
            menu.pivotY = 0f
            menu.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240)
                .setInterpolator(OvershootInterpolator(1.8f)).start()
            keepOnScreen()
        } else {
            menu.visibility = View.GONE
            keepOnScreen()
        }
    }

    private fun keepOnScreen() {
        root.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val dm = ctx.resources.displayMetrics
        val w = root.measuredWidth
        val h = root.measuredHeight
        lp.x = lp.x.coerceIn(0, (dm.widthPixels - w).coerceAtLeast(0))
        lp.y = lp.y.coerceIn(0, (dm.heightPixels - h).coerceAtLeast(0))
        if (attached) try { wm.updateViewLayout(root, lp) } catch (_: Exception) {}
    }

    private fun onOrbTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                startX = lp.x
                startY = lp.y
                moved = false
                orb.animate().scaleX(0.92f).scaleY(0.92f).setDuration(110).start()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - downX
                val dy = e.rawY - downY
                if (!moved && hypot(dx, dy) > 8f * d) moved = true
                if (moved) {
                    lp.x = startX + dx.toInt()
                    lp.y = startY + dy.toInt()
                    if (attached) try { wm.updateViewLayout(root, lp) } catch (_: Exception) {}
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                orb.animate().scaleX(1f).scaleY(1f).setDuration(240)
                    .setInterpolator(OvershootInterpolator(3f)).start()
                if (moved) keepOnScreen()
                else if (e.actionMasked == MotionEvent.ACTION_UP) {
                    orb.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    toggleMenu()
                }
            }
        }
        return true
    }
}

/** شكل الزر العائم: دائرة داكنة بحلقة ذهبية نابضة ورمز المكبّرة */
class OrbView(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    var paused = false
    private var t = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF01A120B.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * d
        color = Ui.GOLD
    }
    private val pulse = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * d
        color = Ui.GOLD
    }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * d
        strokeCap = Paint.Cap.ROUND
        color = Ui.GOLD
    }
    private val oval = RectF()

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = 26f * d
        val p = (sin(t * 2 * PI).toFloat() + 1f) / 2f
        pulse.alpha = (40 + 70 * (1f - t)).toInt()
        c.drawCircle(cx, cy, r + 2f * d + 7f * d * t, pulse)
        c.drawCircle(cx, cy, r, fill)
        ring.alpha = (170 + 85 * p).toInt()
        c.drawCircle(cx, cy, r, ring)

        val col = if (paused) 0xFFCDBBA4.toInt() else Ui.GOLD
        glyph.color = col
        val lr = 9f * d
        val lx = cx + 2.5f * d
        val ly = cy - 2.5f * d
        c.drawCircle(lx, ly, lr, glyph)
        c.drawLine(lx - lr * 0.72f, ly + lr * 0.72f, cx - 10f * d, cy + 10f * d, glyph)
        if (paused) {
            oval.set(lx - 3f * d, ly - 4f * d, lx - 1f * d, ly + 4f * d)
            c.drawLine(lx - 2.5f * d, ly - 4f * d, lx - 2.5f * d, ly + 4f * d, glyph)
            c.drawLine(lx + 2.5f * d, ly - 4f * d, lx + 2.5f * d, ly + 4f * d, glyph)
        }
    }
}
