package com.almaateeq.mukabbira

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var startBtn: GoldButton
    private lateinit var statusLine: TextView
    private lateinit var preview: PreviewLensView
    private lateinit var zoomVal: TextView
    private lateinit var sizeVal: TextView
    private val modeCards = ArrayList<ModeCard>()
    private val shapeChips = ArrayList<ShapeChip>()
    private lateinit var langBtn: SoftButton
    private lateinit var lightBtn: SoftButton
    private lateinit var consentBtn: SoftButton
    private var waitingOverlay = false
    private var ads: AdsManager? = null
    private var updates: UpdateManager? = null

    private fun dpi(v: Float): Int = Ui.dp(this, v).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        Ui.setup(this)
        window.setBackgroundDrawable(ColorDrawable(Ui.BG0))

        val root = FrameLayout(this)
        root.addView(BackgroundView(this), FrameLayout.LayoutParams(-1, -1))
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            fitsSystemWindows = true
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.dir
            setPadding(dpi(20f), dpi(26f), dpi(20f), dpi(96f))
        }
        scroll.addView(col, FrameLayout.LayoutParams(-1, -2))
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))

        // شريط الإعلان أسفل الشاشة الرئيسية فقط (لا إعلانات فوق التطبيقات الأخرى)
        val bannerHolder = FrameLayout(this).apply {
            setBackgroundColor(Ui.withAlpha(Ui.BG0, 235))
            setOnApplyWindowInsetsListener { v, insets ->
                val bottom = if (Build.VERSION.SDK_INT >= 30) {
                    insets.getInsets(WindowInsets.Type.systemBars()).bottom
                } else {
                    @Suppress("DEPRECATION")
                    insets.systemWindowInsetBottom
                }
                v.setPadding(0, dpi(4f), 0, bottom + dpi(4f))
                insets
            }
        }
        root.addView(bannerHolder, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        tintSystemBars()
        root.post { tintSystemBars() } // بعد التبديل بين الليل والنهار قد يضيع لون أيقونات الشريط الأول

        // ===== اللغة والإضاءة =====
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = L.dir }
        langBtn = SoftButton(this, L.t("English", "العربية")).apply {
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                prefs.english = !prefs.english
                rebuild()
            }
        }
        lightBtn = SoftButton(this, lightLabel()).apply {
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                prefs.light = Light.values()[(prefs.light.ordinal + 1) % Light.values().size]
                rebuild()
            }
        }
        top.addView(lightBtn, LinearLayout.LayoutParams(-2, -2))
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        top.addView(langBtn, LinearLayout.LayoutParams(-2, -2))
        col.addView(top)

        // ===== الرأس =====
        col.addView(text(L.t("المكبّرة", "Al-Mukabbira"), Ui.title(this), if (L.en) 38f else 46f, Ui.ACCENT, Gravity.CENTER), topLp(6f))
        col.addView(
            text(L.t("كبّر ما على شاشتك: حرفًا صغيرًا أو صورة دقيقة", "Magnify what is on your screen: small text or a fine picture"), Ui.body(this), 16f, Ui.MUTED, Gravity.CENTER),
            topLp(2f)
        )

        preview = PreviewLensView(this, prefs)
        col.addView(preview, LinearLayout.LayoutParams(-1, dpi(206f)).apply { topMargin = dpi(20f) })

        // ===== طريقة العمل =====
        col.addView(heading(L.t("طريقة العمل", "How it works")), topLp(26f))
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = L.dir }
        modeCards += ModeCard(this, Mode.TOUCH, L.t("باللمس", "Touch"), L.t("اسحب المقبض الذهبي فتظهر المكبّرة فوق إصبعك وتتبعه، والشاشة تبقى تعمل كالمعتاد", "Drag the golden handle and the lens appears above your finger and follows it. The screen keeps working as usual"))
        modeCards += ModeCard(this, Mode.FLOAT, L.t("عائمة", "Floating"), L.t("تبقى ظاهرة فوق التطبيقات، تسحبها إلى أي مكان، وتغيّر حجمها من ركنها أو بإصبعين", "Stays over your apps. Drag it anywhere, and resize it from its corner or with two fingers"))
        modeCards.forEachIndexed { i, card ->
            card.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                prefs.mode = card.mode
                refreshChoices(true)
                notifyService()
            }
            modes.addView(card, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                if (i == 0) { marginEnd = dpi(6f) } else { marginStart = dpi(6f) }
            })
        }
        col.addView(modes, topLp(10f))

        // ===== الشكل =====
        col.addView(heading(L.t("شكل المكبّرة", "Lens shape")), topLp(24f))
        val shapes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = L.dir }
        Shape.values().forEach { s ->
            val chip = ShapeChip(this, s)
            chip.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                prefs.shape = s
                refreshChoices(true)
                notifyService()
            }
            shapeChips += chip
            shapes.addView(chip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dpi(4f)
                marginEnd = dpi(4f)
            })
        }
        col.addView(shapes, topLp(10f))

        // ===== قوة التكبير =====
        zoomVal = valueText()
        col.addView(row(heading(L.t("قوة التكبير", "Zoom")), zoomVal), topLp(24f))
        col.addView(slider(
            max = ((Prefs.MAX_ZOOM - Prefs.MIN_ZOOM) * 2f).roundToInt(),
            value = ((prefs.zoom - Prefs.MIN_ZOOM) * 2f).roundToInt()
        ) { p ->
            prefs.zoom = Prefs.MIN_ZOOM + p / 2f
            zoomVal.text = Ui.zoomText(prefs.zoom)
            preview.invalidate()
        }, topLp(2f))

        // ===== الحجم =====
        sizeVal = valueText()
        col.addView(row(heading(L.t("حجم المكبّرة", "Lens size")), sizeVal), topLp(14f))
        col.addView(slider(
            max = (Prefs.MAX_SIZE - Prefs.MIN_SIZE) / 10,
            value = (prefs.sizeDp - Prefs.MIN_SIZE) / 10
        ) { p ->
            prefs.sizeDp = Prefs.MIN_SIZE + p * 10
            sizeVal.text = sizeLabel()
            preview.invalidate()
        }, topLp(2f))

        // ===== التشغيل =====
        startBtn = GoldButton(this)
        startBtn.setOnClickListener { onStartClicked() }
        col.addView(startBtn, topLp(22f).apply { height = dpi(84f) })

        statusLine = text("", Ui.bold(this), 14f, Ui.TEAL, Gravity.CENTER)
        col.addView(statusLine, topLp(4f))

        col.addView(
            text(
                L.t("تحتاج المكبّرة إذنين: الظهور فوق التطبيقات، وتصوير الشاشة لترى ما تحتها فتكبّره. " +
                    "ما دامت تعمل يظهر رمز التصوير في شريط الحالة، وتغلقها من الزر العائم أو من الإشعار.",
                    "The magnifier needs two permissions: display over other apps, and screen capture so it can see and enlarge what is under it. " +
                    "While it runs, the capture icon shows in the status bar. Close it from the floating button or the notification."),
                Ui.body(this), 13f, if (Ui.day) Ui.MUTED else Ui.withAlpha(Ui.MUTED, 210), Gravity.CENTER
            ).apply { setLineSpacing(0f, 1.3f) },
            topLp(14f)
        )

        // ===== الخصوصية والتواصل =====
        val links = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = L.dir }
        links.addView(SoftButton(this, L.t("سياسة الخصوصية", "Privacy policy")).apply {
            setOnClickListener { openPrivacy() }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dpi(5f) })
        links.addView(SoftButton(this, L.t("راسلنا", "Contact us")).apply {
            setOnClickListener { contact() }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dpi(5f) })
        col.addView(links, topLp(20f))
        consentBtn = SoftButton(this, L.t("تغيير موافقة الإعلانات", "Change ads consent")).apply {
            visibility = View.GONE
            setOnClickListener { ads?.showConsentOptions() }
        }
        col.addView(consentBtn, topLp(10f))

        refreshChoices(false)
        zoomVal.text = Ui.zoomText(prefs.zoom)
        sizeVal.text = sizeLabel()
        val first = savedInstanceState == null
        if (first) entrance(col)

        ads = AdsManager(this, bannerHolder).also {
            it.onConsent = Runnable { refreshConsentButton() }
            it.start()
        }
        refreshConsentButton()
        updates = UpdateManager(this, root).also { it.start() }
        if (first) root.postDelayed({ if (!isFinishing) Feedback.maybeAsk(this) }, 1500)
        else notifyService()
    }

    // ===== اللغة والإضاءة والروابط =====

    private fun lightLabel(): String = when (prefs.light) {
        Light.AUTO -> L.t("الإضاءة: تلقائي", "Light: Auto")
        Light.DAY -> L.t("الإضاءة: نهار", "Light: Day")
        Light.NIGHT -> L.t("الإضاءة: ليل", "Light: Night")
    }

    /** يعيد بناء الشاشة باللغة أو الإضاءة الجديدة */
    private fun rebuild() = recreate()

    @Suppress("DEPRECATION")
    private fun tintSystemBars() {
        window.statusBarColor = Ui.BG0
        window.navigationBarColor = Ui.BG0
        if (Build.VERSION.SDK_INT >= 30) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (Ui.day) mask else 0, mask)
        } else {
            window.decorView.systemUiVisibility = if (Ui.day) {
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            } else 0
        }
    }

    private fun refreshConsentButton() {
        consentBtn.visibility = if (ads?.canChangeConsent() == true) View.VISIBLE else View.GONE
    }

    private fun openPrivacy() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL)))
        } catch (e: Exception) {
            toast(PRIVACY_URL)
        }
    }

    private fun contact() {
        val subject = L.t("المكبّرة", "Al-Mukabbira") + " " + BuildConfig.VERSION_NAME
        val about = "\n\n" + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE
        try {
            startActivity(Intent(Intent.ACTION_SENDTO,
                Uri.parse("mailto:$EMAIL?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(about))))
        } catch (e: Exception) {
            toast(L.t("راسلنا على: ", "Write to us at: ") + EMAIL)
        }
    }

    override fun onPause() {
        ads?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        ads?.destroy()
        updates?.destroy()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        if (waitingOverlay) {
            waitingOverlay = false
            if (Settings.canDrawOverlays(this)) requestCapture()
            else toast(L.t("لم يُمنح إذن الظهور فوق التطبيقات بعد", "Permission to display over other apps is not granted yet"))
        }
        refreshRunning()
        ads?.resume()
        updates?.resume()
    }

    // ===== التشغيل والأذونات =====

    private fun onStartClicked() {
        if (MagnifierService.running) {
            startService(Intent(this, MagnifierService::class.java).setAction(MagnifierService.ACTION_STOP))
            Feedback.win(this) // انتهت جلسة تكبير بنجاح
            startBtn.postDelayed({
                refreshRunning()
                // استراحة طبيعية: انتهت جلسة التكبير
                ads?.maybeShowInterstitial()
            }, 350)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && !prefs.askedNotif &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            prefs.askedNotif = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            return
        }
        continueStart()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF) continueStart()
    }

    private fun continueStart() {
        if (!Settings.canDrawOverlays(this)) {
            waitingOverlay = true
            toast(L.t("فعّل «الظهور فوق التطبيقات» للمكبّرة، ثم ارجع", "Turn on “Display over other apps” for المكبّرة, then come back"))
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            }
            return
        }
        requestCapture()
    }

    private fun requestCapture() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val intent = if (Build.VERSION.SDK_INT >= 34) {
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            mpm.createScreenCaptureIntent()
        }
        try {
            startActivityForResult(intent, REQ_CAPTURE)
        } catch (e: Exception) {
            toast(L.t("تعذّر فتح نافذة إذن تصوير الشاشة", "Could not open the screen capture permission window"))
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (updates?.onResult(requestCode, resultCode) == true) return
        if (requestCode != REQ_CAPTURE) return
        if (resultCode == RESULT_OK && data != null) {
            val i = Intent(this, MagnifierService::class.java)
                .setAction(MagnifierService.ACTION_START)
                .putExtra(MagnifierService.EXTRA_CODE, resultCode)
                .putExtra(MagnifierService.EXTRA_DATA, data)
            startForegroundService(i)
            toast(if (prefs.mode == Mode.TOUCH) L.t("المكبّرة تعمل: اسحب المقبض الذهبي لتظهر", "The magnifier is on: drag the golden handle to show it") else L.t("المكبّرة تعمل: اسحبها إلى ما تريد", "The magnifier is on: drag it to what you want to read"))
            moveTaskToBack(true)
        } else {
            toast(L.t("لم يُسمح بتصوير الشاشة، فلا تستطيع المكبّرة رؤية ما تحتها", "Screen capture was not allowed, so the magnifier cannot see what is under it"))
        }
    }

    private fun notifyService() {
        if (MagnifierService.running) {
            try {
                startService(Intent(this, MagnifierService::class.java).setAction(MagnifierService.ACTION_APPLY))
            } catch (_: Exception) {}
        }
    }

    private fun refreshRunning() {
        val on = MagnifierService.running
        startBtn.text = if (on) L.t("أوقف المكبّرة", "Stop the magnifier") else L.t("شغّل المكبّرة", "Start the magnifier")
        startBtn.danger = on
        statusLine.text = if (on) L.t("المكبّرة تعمل الآن، وتجد أدواتها في الزر العائم", "The magnifier is on. Its tools are in the floating button") else ""
        statusLine.visibility = if (on) View.VISIBLE else View.GONE
    }

    private fun refreshChoices(smooth: Boolean) {
        modeCards.forEach { it.setChosen(it.mode == prefs.mode, smooth) }
        shapeChips.forEach { it.chosen = it.shape == prefs.shape }
        preview.invalidate()
    }

    private fun sizeLabel(): String {
        val p = ((prefs.sizeDp - Prefs.MIN_SIZE) * 100f / (Prefs.MAX_SIZE - Prefs.MIN_SIZE)).roundToInt()
        return when {
            p < 34 -> L.t("صغيرة", "Small")
            p < 67 -> L.t("متوسطة", "Medium")
            else -> L.t("كبيرة", "Large")
        }
    }

    // ===== أدوات بناء الواجهة =====

    private fun text(s: String, face: android.graphics.Typeface, sp: Float, color: Int, grav: Int): TextView =
        TextView(this).apply {
            text = s
            typeface = face
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            setTextColor(color)
            gravity = grav
            textDirection = L.textDir
        }

    private fun heading(s: String): TextView = text(s, Ui.bold(this), 18f, Ui.TEXT, Gravity.START or Gravity.CENTER_VERTICAL)

    private fun valueText(): TextView = text("", Ui.bold(this), 18f, Ui.ACCENT, Gravity.END or Gravity.CENTER_VERTICAL)

    private fun row(a: View, b: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = L.dir
        gravity = Gravity.CENTER_VERTICAL
        addView(a, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun topLp(dp: Float) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(dp) }

    private fun slider(max: Int, value: Int, onChange: (Int) -> Unit): SeekBar = SeekBar(this).apply {
        this.max = max
        progress = value.coerceIn(0, max)
        layoutDirection = L.dir
        progressTintList = ColorStateList.valueOf(Ui.ACCENT)
        progressBackgroundTintList = ColorStateList.valueOf(Ui.withAlpha(Ui.ACCENT, 70))
        thumbTintList = ColorStateList.valueOf(Ui.ACCENT)
        minimumHeight = dpi(48f)
        setPadding(dpi(14f), dpi(14f), dpi(14f), dpi(14f))
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) onChange(p)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {
                s?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                notifyService()
            }
        })
    }

    /** دخول العناصر بتتابع وارتفاع لطيف */
    private fun entrance(col: LinearLayout) {
        val ease = PathInterpolator(0.23f, 1f, 0.32f, 1f)
        for (i in 0 until col.childCount) {
            val v = col.getChildAt(i)
            v.alpha = 0f
            v.translationY = Ui.dp(this, 26f)
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(60L + i * 55L).setDuration(520).setInterpolator(ease).start()
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    companion object {
        private const val REQ_CAPTURE = 41
        private const val REQ_NOTIF = 42
        const val PRIVACY_URL = "https://taroot80-blip.github.io/Dar-alemaam-alsadig/mukabbira/privacy.html"
        const val EMAIL = "taroot80@gmail.com"
    }
}
