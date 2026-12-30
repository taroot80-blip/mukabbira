package com.almaateeq.mukabbira

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * التحديث داخل التطبيق من Google Play (In-App Updates) بنوعيه:
 *  - المرن (الافتراضي): يُنزَّل التحديث في الخلفية والمستخدم يعمل، ثم يظهر شريط ذهبي «أعد التشغيل».
 *  - الإجباري (الفوري): شاشة Google Play بملء الشاشة لا يُكمل المستخدم دونها،
 *    ويعمل حين تكون أولوية الإصدار في Play «تحديثًا ضروريًا» (inAppUpdatePriority من 4 إلى 5).
 * إن ألغى المستخدم التحديث الإجباري أُعيد عرضه، فإن أصرّ أُغلق التطبيق.
 */
class UpdateManager(private val act: Activity, private val root: FrameLayout) {

    private val aum: AppUpdateManager = AppUpdateManagerFactory.create(act)
    private var bar: View? = null
    private var forcing = false

    private val listener = InstallStateUpdatedListener { st ->
        if (st.installStatus() == InstallStatus.DOWNLOADED) showRestartBar()
    }

    fun start() {
        aum.registerListener(listener)
        aum.appUpdateInfo.addOnSuccessListener { info ->
            if (info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE) return@addOnSuccessListener
            val urgent = info.updatePriority() >= URGENT_PRIORITY
            when {
                urgent && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> startImmediate(info)
                info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> startFlexible(info)
                info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> startImmediate(info)
            }
        }
    }

    /** يُستدعى من onResume: يكمل التحديث الإجباري إن قُطع، ويُظهر شريط إعادة التشغيل إن اكتمل التنزيل. */
    fun resume() {
        aum.appUpdateInfo.addOnSuccessListener { info ->
            if (info.installStatus() == InstallStatus.DOWNLOADED) showRestartBar()
            if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) startImmediate(info)
        }
    }

    /** يُستدعى من onActivityResult. يعيد true إن كان الطلب طلب تحديث. */
    fun onResult(requestCode: Int, resultCode: Int): Boolean {
        if (requestCode == REQ_IMMEDIATE) {
            if (resultCode != Activity.RESULT_OK) {
                if (forcing) act.finishAffinity()   // رفض التحديث الضروري للمرة الثانية
                else { forcing = true; start() }      // يُعرض مرة أخرى
            }
            return true
        }
        return requestCode == REQ_FLEXIBLE
    }

    fun destroy() = aum.unregisterListener(listener)

    private fun startImmediate(info: AppUpdateInfo) {
        try {
            aum.startUpdateFlowForResult(info, act, AppUpdateOptions.defaultOptions(AppUpdateType.IMMEDIATE), REQ_IMMEDIATE)
        } catch (_: Exception) { }
    }

    private fun startFlexible(info: AppUpdateInfo) {
        try {
            aum.startUpdateFlowForResult(info, act, AppUpdateOptions.defaultOptions(AppUpdateType.FLEXIBLE), REQ_FLEXIBLE)
        } catch (_: Exception) { }
    }

    /** شريط ذهبي حيّ أعلى الشاشة: «التحديث جاهز» وزر «أعد التشغيل». */
    private fun showRestartBar() {
        if (bar != null) return
        val dp = { v: Float -> Ui.dp(act, v).toInt() }
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = L.dir
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.card(act, 18f, Ui.withAlpha(Ui.BG1, 245), Ui.withAlpha(Ui.GOLD, 170), 1.5f)
            setPadding(dp(16f), dp(12f), dp(12f), dp(12f))
            elevation = Ui.dp(act, 12f)
        }
        row.addView(TextView(act).apply {
            text = L.t("نُزّل تحديث جديد للمكبّرة", "A new update is ready")
            typeface = Ui.bold(act)
            textSize = 15f
            setTextColor(Ui.TEXT)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(act).apply {
            text = L.t("أعد التشغيل", "Restart")
            typeface = Ui.bold(act)
            textSize = 15f
            setTextColor(Ui.INK)
            gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Ui.GOLD_LIGHT, Ui.GOLD)).apply {
                cornerRadius = Ui.dp(act, 14f)
            }
            setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                aum.completeUpdate()
            }
        })
        val lp = FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
            setMargins(dp(14f), dp(42f), dp(14f), 0)
        }
        root.addView(row, lp)
        bar = row
        row.translationY = -Ui.dp(act, 120f)
        row.alpha = 0f
        row.animate().translationY(0f).alpha(1f).setDuration(560).setInterpolator(OvershootInterpolator(1.1f)).start()
    }

    companion object {
        /** أولوية الإصدار في Play التي تجعل التحديث ضروريًا (إجباريًا). */
        const val URGENT_PRIORITY = 4
        const val REQ_IMMEDIATE = 71
        const val REQ_FLEXIBLE = 72
    }
}
