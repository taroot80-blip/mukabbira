package com.almaateeq.mukabbira

import android.content.Context

enum class Mode { TOUCH, FLOAT }

enum class Shape(val label: String) {
    CIRCLE("دائرية"),
    SQUARE("مربعة"),
    TALL("عمودية"),
    WIDE("عرضية")
}

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("mukabbira", Context.MODE_PRIVATE)

    var mode: Mode
        get() = Mode.values()[sp.getInt("mode", 0).coerceIn(0, Mode.values().size - 1)]
        set(v) { sp.edit().putInt("mode", v.ordinal).apply() }

    var shape: Shape
        get() = Shape.values()[sp.getInt("shape", 0).coerceIn(0, Shape.values().size - 1)]
        set(v) { sp.edit().putInt("shape", v.ordinal).apply() }

    /** قوة التكبير من 1.5 إلى 6 */
    var zoom: Float
        get() = sp.getFloat("zoom", 2.5f).coerceIn(MIN_ZOOM, MAX_ZOOM)
        set(v) { sp.edit().putFloat("zoom", v.coerceIn(MIN_ZOOM, MAX_ZOOM)).apply() }

    /** الحجم الأساسي للمكبّرة بوحدة dp */
    var sizeDp: Int
        get() = sp.getInt("size", 190).coerceIn(MIN_SIZE, MAX_SIZE)
        set(v) { sp.edit().putInt("size", v.coerceIn(MIN_SIZE, MAX_SIZE)).apply() }

    var lensX: Int
        get() = sp.getInt("lx", Int.MIN_VALUE)
        set(v) { sp.edit().putInt("lx", v).apply() }

    var lensY: Int
        get() = sp.getInt("ly", Int.MIN_VALUE)
        set(v) { sp.edit().putInt("ly", v).apply() }

    var askedNotif: Boolean
        get() = sp.getBoolean("askedNotif", false)
        set(v) { sp.edit().putBoolean("askedNotif", v).apply() }

    companion object {
        const val MIN_ZOOM = 1.5f
        const val MAX_ZOOM = 6f
        const val MIN_SIZE = 120
        const val MAX_SIZE = 280
    }
}
