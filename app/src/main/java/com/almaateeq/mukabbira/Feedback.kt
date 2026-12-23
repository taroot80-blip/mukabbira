package com.almaateeq.mukabbira

import android.app.Activity
import com.google.android.play.core.review.ReviewManagerFactory

/**
 * طلب التقييم من داخل التطبيق (قالب ثابت لكل تطبيقات المعاتيق):
 * يُحسب نجاح حقيقي عند انتهاء جلسة تكبير، ولا يُطلب التقييم عند أول فتح.
 * يُطلب عند فتح التطبيق التالي بعد 3 جلسات على الأقل، ومرة كل 60 يومًا على الأكثر،
 * فلا يتزاحم مع الإعلان الذي يظهر عند إيقاف المكبّرة. والنافذة هي نافذة Google Play الرسمية.
 */
object Feedback {
    private const val GAP = 60L * 24 * 60 * 60 * 1000

    fun win(a: Activity) {
        val p = a.getSharedPreferences("feedback", 0)
        p.edit().putInt("wins", p.getInt("wins", 0) + 1).apply()
    }

    fun maybeAsk(a: Activity) {
        val p = a.getSharedPreferences("feedback", 0)
        val now = System.currentTimeMillis()
        if (p.getInt("wins", 0) < 3 || now - p.getLong("asked", 0) < GAP) return
        p.edit().putLong("asked", now).apply()
        val m = ReviewManagerFactory.create(a)
        m.requestReviewFlow().addOnCompleteListener { t ->
            if (t.isSuccessful && !a.isFinishing) m.launchReviewFlow(a, t.result)
        }
    }
}
