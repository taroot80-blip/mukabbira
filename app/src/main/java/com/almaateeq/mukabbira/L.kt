package com.almaateeq.mukabbira

import android.text.TextDirectionHeuristic
import android.text.TextDirectionHeuristics
import android.view.View

/** لغة الواجهة: العربية هي الأصل، والإنجليزية بزر أعلى الشاشة */
object L {
    var en = false

    fun t(ar: String, english: String): String = if (en) english else ar

    val dir: Int get() = if (en) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL
    val textDir: Int get() = if (en) View.TEXT_DIRECTION_LTR else View.TEXT_DIRECTION_RTL
    val heuristic: TextDirectionHeuristic
        get() = if (en) TextDirectionHeuristics.LTR else TextDirectionHeuristics.RTL
}
