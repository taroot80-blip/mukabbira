package com.almaateeq.mukabbira

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import java.util.Locale

object Ui {
    const val GOLD = 0xFFF2B632.toInt()
    const val GOLD_LIGHT = 0xFFFAD27A.toInt()
    const val GOLD_DEEP = 0xFFB97C0E.toInt()
    const val INK = 0xFF1A120B.toInt()
    const val BG0 = 0xFF0B0805.toInt()
    const val BG1 = 0xFF2A1D12.toInt()
    const val BG2 = 0xFF1A120B.toInt()
    const val CARD = 0xBF140E09.toInt()
    const val CARD_ON = 0xE02A1D12.toInt()
    const val TEXT = 0xFFF5EBDD.toInt()
    const val MUTED = 0xFFCDBBA4.toInt()
    const val TEAL = 0xFF14B8A6.toInt()
    const val RED = 0xFFEF4444.toInt()

    private var fBody: Typeface? = null
    private var fBold: Typeface? = null
    private var fTitle: Typeface? = null

    fun body(ctx: Context): Typeface =
        fBody ?: safeFont(ctx, R.font.tajawal_medium, Typeface.DEFAULT).also { fBody = it }

    fun bold(ctx: Context): Typeface =
        fBold ?: safeFont(ctx, R.font.tajawal_bold, Typeface.DEFAULT_BOLD).also { fBold = it }

    fun title(ctx: Context): Typeface =
        fTitle ?: safeFont(ctx, R.font.amiri_bold, Typeface.DEFAULT_BOLD).also { fTitle = it }

    private fun safeFont(ctx: Context, id: Int, fallback: Typeface): Typeface =
        try { ctx.resources.getFont(id) } catch (e: Exception) { fallback }

    fun dp(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.density

    fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    fun card(
        ctx: Context,
        radiusDp: Float = 20f,
        fill: Int = CARD,
        stroke: Int = withAlpha(GOLD, 80),
        strokeDp: Float = 1f
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(ctx, radiusDp)
        setColor(fill)
        setStroke(dp(ctx, strokeDp).toInt().coerceAtLeast(1), stroke)
    }

    private val ar = Locale("ar")
    fun zoomText(z: Float): String = String.format(ar, "%.1f×", z)
    fun intText(v: Int): String = String.format(ar, "%d", v)
}
