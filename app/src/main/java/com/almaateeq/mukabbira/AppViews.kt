package com.almaateeq.mukabbira

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private fun loop(ms: Long, onTick: (Float) -> Unit): ValueAnimator =
    ValueAnimator.ofFloat(0f, 1f).apply {
        duration = ms
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { onTick(it.animatedValue as Float) }
    }

/** الخلفية: تدرج داكن دافئ، ونقش نجمي خافت، وخطوط ليزر ذهبية تعبرها */
class BackgroundView(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val base = Paint()
    private val warm = Paint()
    private val pattern = Paint()
    private val laserFaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1f * d
        color = Ui.withAlpha(Ui.ACCENT, 16)
    }
    private val laser = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.6f * d
        strokeCap = Paint.Cap.ROUND
    }
    private var t = 0f
    private val anim = loop(16000) { t = it; invalidate() }
    private val angles = floatArrayOf(-0.42f, 0.36f, -0.18f)
    private val offsets = floatArrayOf(0.18f, 0.55f, 0.86f)
    private val colors = intArrayOf(Ui.ACCENT, Ui.TEAL, if (Ui.day) Ui.GOLD_DEEP else Ui.GOLD_LIGHT)

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        base.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(Ui.BG0, Ui.BG1, Ui.BG2), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        warm.shader = RadialGradient(
            w * 0.5f, h * 0.1f, w * 0.9f,
            Ui.withAlpha(Ui.GOLD, 38), Ui.withAlpha(Ui.GOLD, 0), Shader.TileMode.CLAMP
        )
        pattern.shader = BitmapShader(starTile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    private fun starTile(): Bitmap {
        val s = (76 * d).toInt().coerceAtLeast(8)
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * d
            color = Ui.withAlpha(Ui.ACCENT, 22)
        }
        val cx = s / 2f
        val r = s * 0.17f
        c.drawRect(cx - r, cx - r, cx + r, cx + r, p)
        c.save()
        c.rotate(45f, cx, cx)
        c.drawRect(cx - r, cx - r, cx + r, cx + r, p)
        c.restore()
        c.drawCircle(cx, cx, r * 0.45f, p)
        return b
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (ValueAnimator.areAnimatorsEnabled()) anim.start()
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawRect(0f, 0f, w, h, base)
        c.drawRect(0f, 0f, w, h, pattern)
        c.drawRect(0f, 0f, w, h, warm)

        val len = w + h
        for (i in angles.indices) {
            val a = angles[i]
            val ux = cos(a)
            val uy = sin(a)
            val dir = if (i % 2 == 0) 1f else -1f
            val frac = (((offsets[i] + t * 0.12f * dir) % 1f) + 1f) % 1f
            val oy = h * frac
            val x0 = -len * 0.5f * ux + w / 2f
            val y0 = oy - len * 0.5f * uy
            val x1 = x0 + len * ux
            val y1 = y0 + len * uy
            c.drawLine(x0, y0, x1, y1, laserFaint)
            // ومضة الليزر تجري على الخط
            val k = ((t * (1.6f + i * 0.5f)) + i * 0.33f) % 1f
            val hx = x0 + (x1 - x0) * k
            val hy = y0 + (y1 - y0) * k
            val tail = 150f * d
            val tx = hx - ux * tail
            val ty = hy - uy * tail
            laser.shader = LinearGradient(
                tx, ty, hx, hy,
                Ui.withAlpha(colors[i], 0), Ui.withAlpha(colors[i], 170), Shader.TileMode.CLAMP
            )
            c.drawLine(tx, ty, hx, hy, laser)
        }
    }
}

/** المعاينة الحية: مكبّرة تطفو فوق فقرة عربية بالشكل والقوة المختارين */
class PreviewLensView(ctx: Context, private val prefs: Prefs) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val renderer = LensRenderer(d, Ui.withAlpha(Ui.BG0, 255))
    private var page: Bitmap? = null
    private val rect = RectF()
    private var t = 0f
    private var ring = 0f
    private val anim = loop(14000) { t = it; ring = (it * 4f) % 1f; invalidate() }

    private val sample = L.t("تقرّب المكبّرة إليك ما صغُر على الشاشة: سطرًا في كتاب، أو رقمًا في فاتورة، " +
        "أو تفصيلًا دقيقًا في صورة. اختر شكلها وقوّتها، ثم حرّكها بإصبعك أو دعها تطفو فوق " +
        "تطبيقاتك، فترى الحروف واضحة دون أن تُجهد عينيك. وحين تنتهي أغلقها من الزر العائم بلمسة واحدة.",
        "The magnifier brings small things on your screen closer: a line in a book, a number on a bill, " +
        "or a fine detail in a picture. Choose its shape and strength, then move it with your finger or let it " +
        "float over your apps, and read clearly without straining your eyes. When you are done, close it from the floating button.")

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w <= 0 || h <= 0) return
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.CARD }
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * d
            color = Ui.withAlpha(Ui.ACCENT, 80)
        }
        val r = RectF(1f, 1f, w - 1f, h - 1f)
        c.drawRoundRect(r, 22f * d, 22f * d, card)
        c.drawRoundRect(r, 22f * d, 22f * d, edge)

        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ui.withAlpha(Ui.TEXT, 215)
            typeface = Ui.body(context)
            textSize = 12.5f * resources.displayMetrics.scaledDensity
        }
        val padH = (18 * d).toInt()
        val lw = (w - padH * 2).coerceAtLeast(10)
        val layout = StaticLayout.Builder.obtain(sample, 0, sample.length, tp, lw)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(L.heuristic)
            .setLineSpacing(0f, 1.35f)
            .setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
            .build()
        c.save()
        c.translate(padH.toFloat(), ((h - layout.height) / 2f).coerceAtLeast(12f * d))
        layout.draw(c)
        c.restore()
        page?.recycle()
        page = b
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        anim.start()
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val b = page ?: return
        c.drawBitmap(b, 0f, 0f, null)
        val w = width.toFloat()
        val h = height.toFloat()
        val raw = LensGeo.size(prefs.shape, prefs.sizeDp * d)
        val f = min(1f, min(h * 0.74f / raw[1], w * 0.62f / raw[0]))
        val lw = raw[0] * f
        val lh = raw[1] * f
        val ax = (w / 2f - lw / 2f - 14f * d).coerceAtLeast(0f)
        val ay = (h / 2f - lh / 2f - 12f * d).coerceAtLeast(0f)
        val cx = w / 2f + ax * sin(t * 2f * PI.toFloat())
        val cy = h / 2f + ay * sin(t * 4f * PI.toFloat() + 0.7f)
        rect.set(cx - lw / 2f, cy - lh / 2f, cx + lw / 2f, cy + lh / 2f)
        renderer.draw(c, rect, prefs.shape, b, b.width, b.height, cx, cy, prefs.zoom, ring)
    }
}

/** الزر الذهبي الرئيسي: بارز ثلاثي الأبعاد، بنبض توهج ولمعة تعبره وارتداد عند الضغط */
class GoldButton(ctx: Context) : TextView(ctx) {
    private val d = resources.displayMetrics.density
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val g = RectF()
    private val clip = Path()
    private var t = 0f
    private val anim = loop(2800) { t = it; invalidate() }

    var danger = false
        set(v) { field = v; rebuild(); invalidate() }

    init {
        gravity = Gravity.CENTER
        typeface = Ui.bold(ctx)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
        setTextColor(Ui.INK)
        minHeight = (72 * d).toInt()
        setPadding((24 * d).toInt(), 0, (24 * d).toInt(), (4 * d).toInt())
        isClickable = true
        isFocusable = true
    }

    private fun base(): Int = if (danger) Ui.RED else Ui.GOLD
    private fun deep(): Int = if (danger) 0xFF9B2222.toInt() else Ui.GOLD_DEEP
    private fun light(): Int = if (danger) 0xFFF87171.toInt() else Ui.GOLD_LIGHT

    private fun rebuild() {
        val inset = 8f * d
        r.set(inset, inset, width - inset, height - inset - 5f * d)
        body.shader = LinearGradient(0f, r.top, 0f, r.bottom, light(), base(), Shader.TileMode.CLAMP)
        shade.color = deep()
        glow.color = base()
        setTextColor(if (danger) 0xFFFFFFFF.toInt() else Ui.INK)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        rebuild()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        anim.start()
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> animate().scaleX(0.97f).scaleY(0.97f).setDuration(120).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                animate().scaleX(1f).scaleY(1f).setDuration(260)
                    .setInterpolator(OvershootInterpolator(3f)).start()
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        val rad = 20f * d
        val pulse = (sin(t * 2f * PI.toFloat()) + 1f) / 2f
        for (i in 3 downTo 1) {
            val e = i * 2.4f * d
            g.set(r.left - e, r.top - e, r.right + e, r.bottom + 5f * d + e)
            glow.alpha = ((10 + (3 - i) * 9) * (0.55f + 0.45f * pulse)).toInt()
            canvas.drawRoundRect(g, rad + e, rad + e, glow)
        }
        g.set(r.left, r.top + 5f * d, r.right, r.bottom + 5f * d)
        canvas.drawRoundRect(g, rad, rad, shade)
        canvas.drawRoundRect(r, rad, rad, body)

        // لمعة تعبر الزر في أول الدورة
        if (t < 0.42f) {
            val k = t / 0.42f
            val band = 46f * d
            val x = r.left - band + (r.width() + band * 2f) * k
            clip.reset()
            clip.addRoundRect(r, rad, rad, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(clip)
            shine.shader = LinearGradient(
                x - band, r.top, x + band, r.bottom,
                intArrayOf(0x00FFFFFF, 0x99FFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(r, shine)
            canvas.restore()
        }
        super.onDraw(canvas)
    }
}

/** أيقونة طريقة العمل */
class ModeIcon(ctx: Context, private val mode: Mode) : View(ctx) {
    private val d = resources.displayMetrics.density
    var active = false
    private var t = 0f
    private val anim = loop(2600) { t = it; if (active) invalidate() }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * d
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rr = RectF()

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val col = if (active) Ui.ACCENT else Ui.MUTED
        stroke.color = col
        dot.color = col
        val w = width.toFloat()
        val h = height.toFloat()
        val wave = if (active) sin(t * 2f * PI.toFloat()) else 0f
        if (mode == Mode.TOUCH) {
            val fx = w / 2f + wave * w * 0.18f
            val fy = h * 0.8f
            c.drawCircle(fx, h * 0.34f, w * 0.22f, stroke)
            stroke.alpha = 110
            c.drawLine(fx, h * 0.34f + w * 0.22f, fx, fy - 6f * d, stroke)
            stroke.alpha = 255
            c.drawCircle(fx, fy, 5f * d, dot)
        } else {
            val bob = wave * 4f * d
            rr.set(w * 0.2f, h * 0.22f + bob, w * 0.8f, h * 0.7f + bob)
            c.drawRoundRect(rr, 9f * d, 9f * d, stroke)
            val a = 5f * d
            val cx = w / 2f
            // أسهم التحريك في الاتجاهات الأربعة
            c.drawLine(cx, h * 0.08f, cx - a, h * 0.08f + a, stroke)
            c.drawLine(cx, h * 0.08f, cx + a, h * 0.08f + a, stroke)
            c.drawLine(cx, h * 0.92f, cx - a, h * 0.92f - a, stroke)
            c.drawLine(cx, h * 0.92f, cx + a, h * 0.92f - a, stroke)
            c.drawLine(w * 0.06f, h * 0.46f, w * 0.06f + a, h * 0.46f - a, stroke)
            c.drawLine(w * 0.06f, h * 0.46f, w * 0.06f + a, h * 0.46f + a, stroke)
            c.drawLine(w * 0.94f, h * 0.46f, w * 0.94f - a, h * 0.46f - a, stroke)
            c.drawLine(w * 0.94f, h * 0.46f, w * 0.94f - a, h * 0.46f + a, stroke)
        }
    }
}

/** بطاقة اختيار طريقة العمل */
class ModeCard(ctx: Context, val mode: Mode, title: String, desc: String) : LinearLayout(ctx) {
    private val d = resources.displayMetrics.density
    private val bg = Ui.card(ctx, 20f)
    private val icon = ModeIcon(ctx, mode)

    init {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        layoutDirection = L.dir
        val p = (14 * d).toInt()
        setPadding(p, p, p, p)
        background = bg
        isClickable = true
        isFocusable = true
        addView(icon, LinearLayout.LayoutParams((60 * d).toInt(), (60 * d).toInt()))
        addView(TextView(ctx).apply {
            text = title
            typeface = Ui.bold(ctx)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (6 * d).toInt() })
        addView(TextView(ctx).apply {
            text = desc
            typeface = Ui.body(ctx)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(Ui.MUTED)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.2f)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (4 * d).toInt() })
    }

    fun setChosen(on: Boolean, smooth: Boolean = true) {
        bg.setColor(if (on) Ui.CARD_ON else Ui.CARD)
        bg.setStroke(((if (on) 2f else 1f) * d).toInt(), if (on) Ui.ACCENT else Ui.withAlpha(Ui.ACCENT, 70))
        icon.active = on
        icon.invalidate()
        val s = if (on) 1f else 0.96f
        val a = if (on) 1f else 0.72f
        if (smooth) {
            animate().scaleX(s).scaleY(s).alpha(a).setDuration(260)
                .setInterpolator(OvershootInterpolator(1.8f)).start()
        } else {
            scaleX = s; scaleY = s; alpha = a
        }
    }
}

/** زر اختيار الشكل */
class ShapeChip(ctx: Context, val shape: Shape) : View(ctx) {
    private val d = resources.displayMetrics.density
    var chosen = false
        set(v) { field = v; invalidate() }
    private val bgFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val iconStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * d
    }
    private val iconFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Ui.bold(ctx)
        textSize = 13.5f * resources.displayMetrics.scaledDensity
    }
    private val box = RectF()
    private val ir = RectF()
    private val path = Path()

    init {
        isClickable = true
        isFocusable = true
        contentDescription = L.t("الشكل ", "Shape: ") + shape.label
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            View.MeasureSpec.getSize(widthMeasureSpec),
            (96 * d).toInt()
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> animate().scaleX(0.94f).scaleY(0.94f).setDuration(110).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                animate().scaleX(1f).scaleY(1f).setDuration(260)
                    .setInterpolator(OvershootInterpolator(3f)).start()
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        box.set(1f * d, 1f * d, w - 1f * d, h - 1f * d)
        bgFill.color = if (chosen) Ui.withAlpha(Ui.ACCENT, 40) else Ui.CARD
        bgEdge.color = if (chosen) Ui.ACCENT else Ui.withAlpha(Ui.ACCENT, 60)
        bgEdge.strokeWidth = (if (chosen) 2f else 1f) * d
        c.drawRoundRect(box, 16f * d, 16f * d, bgFill)
        c.drawRoundRect(box, 16f * d, 16f * d, bgEdge)

        val s = LensGeo.size(shape, 40f * d)
        val k = min(1f, min((w * 0.62f) / s[0], (h * 0.48f) / s[1]))
        val iw = s[0] * k
        val ih = s[1] * k
        val cx = w / 2f
        val cy = h * 0.38f
        ir.set(cx - iw / 2f, cy - ih / 2f, cx + iw / 2f, cy + ih / 2f)
        LensGeo.path(shape, ir, path)
        iconStroke.color = if (chosen) Ui.ACCENT else Ui.MUTED
        iconFill.color = if (chosen) Ui.withAlpha(Ui.ACCENT, 60) else 0x00000000
        c.drawPath(path, iconFill)
        c.drawPath(path, iconStroke)

        label.color = if (chosen) Ui.ACCENT else Ui.TEXT
        c.drawText(shape.label, cx, h - 14f * d, label)
    }
}

/** زر صغير بحد رفيع: اللغة والإضاءة والروابط */
class SoftButton(ctx: Context, label: String) : TextView(ctx) {
    private val d = resources.displayMetrics.density

    init {
        text = label
        gravity = Gravity.CENTER
        typeface = Ui.bold(ctx)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        setTextColor(Ui.TEXT)
        minHeight = (48 * d).toInt()
        setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
        background = Ui.card(ctx, 16f, Ui.CARD, Ui.withAlpha(Ui.ACCENT, 120), 1f)
        isClickable = true
        isFocusable = true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> animate().scaleX(0.95f).scaleY(0.95f).setDuration(110).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                animate().scaleX(1f).scaleY(1f).setDuration(260)
                    .setInterpolator(OvershootInterpolator(3f)).start()
        }
        return super.onTouchEvent(event)
    }
}
