package com.almaateeq.mukabbira

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SweepGradient
import kotlin.math.min

object LensGeo {
    /** يعيد [العرض، الارتفاع] للشكل انطلاقًا من الحجم الأساسي */
    fun size(shape: Shape, base: Float): FloatArray = when (shape) {
        Shape.CIRCLE, Shape.SQUARE -> floatArrayOf(base, base)
        Shape.TALL -> floatArrayOf(base * 0.72f, base * 1.38f)
        Shape.WIDE -> floatArrayOf(base * 1.6f, base * 0.68f)
    }

    /** الدائرة دائرة، والبقية مستطيلات بحواف مستديرة مثل أزرار لوحة المفاتيح */
    fun path(shape: Shape, r: RectF, out: Path) {
        out.reset()
        if (shape == Shape.CIRCLE) {
            out.addOval(r, Path.Direction.CW)
        } else {
            val rad = min(r.width(), r.height()) * 0.2f
            out.addRoundRect(r, rad, rad, Path.Direction.CW)
        }
    }
}

/** يرسم المكبّرة: هالة ذهبية، والصورة المكبَّرة داخل الشكل، وإطار ذهبي تدور عليه لمعة */
class LensRenderer(private val density: Float, backing: Int = 0xFF140E09.toInt()) {
    private val path = Path()
    private val matrix = Matrix()
    private val clip = RectF()
    private val shineMatrix = Matrix()

    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = backing }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Ui.GOLD
    }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        color = Ui.GOLD
    }
    private val innerEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = 0x55000000
    }
    private val sweep = SweepGradient(
        0f, 0f,
        intArrayOf(0x00FFFFFF, 0x00FFFFFF, 0xFFFFF4D6.toInt(), 0x00FFFFFF),
        floatArrayOf(0f, 0.74f, 0.88f, 1f)
    )
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.4f * density
        shader = sweep
    }

    /**
     * cx و cy: مركز المنطقة المصدر داخل الصورة بالبكسل.
     * validW و validH: الجزء الصالح من الصورة.
     */
    fun draw(
        c: Canvas, r: RectF, shape: Shape, snap: Bitmap?, validW: Int, validH: Int,
        cx: Float, cy: Float, zoom: Float, phase: Float
    ) {
        LensGeo.path(shape, r, path)

        for (i in 3 downTo 1) {
            halo.strokeWidth = (2f + i * 5f) * density
            halo.alpha = 14 + (3 - i) * 18
            c.drawPath(path, halo)
        }

        c.save()
        c.clipPath(path)
        c.drawRect(r, fill)
        if (snap != null && !snap.isRecycled && validW > 0 && validH > 0) {
            val left = r.centerX() - cx * zoom
            val top = r.centerY() - cy * zoom
            clip.set(left, top, left + validW * zoom, top + validH * zoom)
            c.clipRect(clip)
            matrix.setScale(zoom, zoom)
            matrix.postTranslate(left, top)
            c.drawBitmap(snap, matrix, bmpPaint)
        }
        c.restore()

        c.drawPath(path, innerEdge)
        c.drawPath(path, border)

        shineMatrix.setRotate(phase * 360f)
        shineMatrix.postTranslate(r.centerX(), r.centerY())
        sweep.setLocalMatrix(shineMatrix)
        c.drawPath(path, shine)
    }
}
