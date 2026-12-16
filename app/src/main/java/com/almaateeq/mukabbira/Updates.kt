package com.almaateeq.mukabbira

import android.app.Activity
import android.app.AlertDialog
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * تحديثات Google Play داخل التطبيق:
 * مرن افتراضيًا، وإجباري فوري إذا كانت أولوية الإصدار في Play 4 أو 5 («تحديث ضروري»).
 */
class Updates(private val activity: Activity) {
    private val manager: AppUpdateManager = AppUpdateManagerFactory.create(activity)
    private var asked = false

    private val listener = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) promptRestart()
    }

    fun check() {
        manager.registerListener(listener)
        manager.appUpdateInfo.addOnSuccessListener { info ->
            if (info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE) return@addOnSuccessListener
            val urgent = info.updatePriority() >= 4
            when {
                urgent && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> start(info, AppUpdateType.IMMEDIATE)
                info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> start(info, AppUpdateType.FLEXIBLE)
            }
        }
    }

    /** يُستدعى في onResume لإكمال تحديث بدأ ولم ينتهِ */
    fun resume() {
        manager.appUpdateInfo.addOnSuccessListener { info ->
            if (info.installStatus() == InstallStatus.DOWNLOADED) promptRestart()
            if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                start(info, AppUpdateType.IMMEDIATE)
            }
        }
    }

    private fun start(info: AppUpdateInfo, type: Int) {
        try {
            @Suppress("DEPRECATION")
            manager.startUpdateFlowForResult(info, activity, AppUpdateOptions.newBuilder(type).build(), REQ)
        } catch (_: Exception) {}
    }

    private fun promptRestart() {
        if (asked || activity.isFinishing) return
        asked = true
        AlertDialog.Builder(activity)
            .setTitle("تحديث المكبّرة جاهز")
            .setMessage("نُزّلت النسخة الجديدة. أعد تشغيل التطبيق الآن لتثبيتها؟")
            .setPositiveButton("إعادة التشغيل") { _, _ -> manager.completeUpdate() }
            .setNegativeButton("لاحقًا") { _, _ -> asked = false }
            .show()
    }

    fun destroy() {
        try { manager.unregisterListener(listener) } catch (_: Exception) {}
    }

    companion object { const val REQ = 51 }
}
