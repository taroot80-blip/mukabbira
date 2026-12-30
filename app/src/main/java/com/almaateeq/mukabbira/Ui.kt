package com.almaateeq.mukabbira

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import java.util.Locale

object Ui {
    const val GOLD = 0xFFF2B632.toInt()
    const val GOLD_LIGHT = 0xFFFAD27A.toInt()
    const val GOLD_DEEP = 0xFFB97C0E.toInt()
    const val INK = 0xFF1A120B.toInt()
    /** الواجهة النهارية: ورق بردي فاتح. والليلية: البصمة الداكنة الدافئة. */
    var day = false
        private set

    private fun c(night: Long, light: Long): Int = (if (day) light else night).toInt()

    val BG0: Int get() = c(0xFF0B0805, 0xFFF8F1E1)
    val BG1: Int get() = c(0xFF2A1D12, 0xFFEFE0C2)
    val BG2: Int get() = c(0xFF1A120B, 0xFFF1E6CF)
    val CARD: Int get() = c(0xBF140E09, 0xF2FBF5E8)
    val CARD_ON: Int get() = c(0xE02A1D12, 0xFFFFF9EA)
    val TEXT: Int get() = c(0xFFF5EBDD, 0xFF2A1F16)
    val MUTED: Int get() = c(0xFFCDBBA4, 0xFF5F4C38)
    val TEAL: Int get() = c(0xFF14B8A6, 0xFF0B6158)
    /** لون النص البارز والحدود: ذهبي في الليل، وذهبي داكن مقروء في النهار */
    val ACCENT: Int get() = c(0xFFF2B632, 0xFF7A4F05)
    /** الأحمر حين يكون لون نص */
    val RED_TEXT: Int get() = c(0xFFEF4444, 0xFFA32A20)
    /** قائمة الزر العائم وأزرارها */
    val MENU: Int get() = c(0xF0140E09, 0xFAF1E6CF)
    val MENU_ITEM: Int get() = c(0xFF231810, 0xFFFBF5E8)
    const val RED = 0xFFEF4444.toInt()

    /** يقرأ اختيار الإضاءة واللغة. يُستدعى قبل بناء أي واجهة. يعيد true إن تغيّر شيء. */
    fun setup(ctx: Context): Boolean {
        val p = Prefs(ctx)
        val night = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val d = when (p.light) { Light.DAY -> true; Light.NIGHT -> false; Light.AUTO -> !night }
        val changed = d != day || p.english != L.en
        day = d
        L.en = p.english
        return changed
    }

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
        stroke: Int = withAlpha(ACCENT, 80),
        strokeDp: Float = 1f
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(ctx, radiusDp)
        setColor(fill)
        setStroke(dp(ctx, strokeDp).toInt().coerceAtLeast(1), stroke)
    }

    private val ar: Locale get() = if (L.en) Locale.ENGLISH else Locale("ar")
    fun zoomText(z: Float): String = String.format(ar, "%.1f×", z)
    fun intText(v: Int): String = String.format(ar, "%d", v)
}
