package com.almaateeq.mukabbira

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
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
    private var waitingOverlay = false
    private var ads: AdsManager? = null
    private var updates: Updates? = null
    private var updates: UpdateManager? = null

    private fun dpi(v: Float): Int = Ui.dp(this, v).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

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
            layoutDirection = View.LAYOUT_DIRECTION_RTL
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

        // ===== الرأس =====
        col.addView(text("المكبّرة", Ui.title(this), 46f, Ui.GOLD, Gravity.CENTER))
        col.addView(
            text("كبّر ما على شاشتك: حرفًا صغيرًا أو صورة دقيقة", Ui.body(this), 16f, Ui.MUTED, Gravity.CENTER),
            topLp(2f)
        )

        preview = PreviewLensView(this, prefs)
        col.addView(preview, LinearLayout.LayoutParams(-1, dpi(206f)).apply { topMargin = dpi(20f) })

        // ===== طريقة العمل =====
        col.addView(heading("طريقة العمل"), topLp(26f))
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        modeCards += ModeCard(this, Mode.TOUCH, "باللمس", "اسحب المقبض الذهبي فتظهر المكبّرة فوق إصبعك وتتبعه، والشاشة تبقى تعمل كالمعتاد")
        modeCards += ModeCard(this, Mode.FLOAT, "عائمة", "تبقى ظاهرة فوق التطبيقات، تسحبها إلى أي مكان، وتغيّر حجمها من ركنها أو بإصبعين")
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
        col.addView(heading("شكل المكبّرة"), topLp(24f))
        val shapes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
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
        col.addView(row(heading("قوة التكبير"), zoomVal), topLp(24f))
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
        col.addView(row(heading("حجم المكبّرة"), sizeVal), topLp(14f))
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
                "تحتاج المكبّرة إذنين: الظهور فوق التطبيقات، وتصوير الشاشة لترى ما تحتها فتكبّره. " +
                    "ما دامت تعمل يظهر رمز التصوير في شريط الحالة، وتغلقها من الزر العائم أو من الإشعار.",
                Ui.body(this), 13f, Ui.withAlpha(Ui.MUTED, 210), Gravity.CENTER
            ).apply { setLineSpacing(0f, 1.3f) },
            topLp(14f)
        )

        refreshChoices(false)
        zoomVal.text = Ui.zoomText(prefs.zoom)
        sizeVal.text = sizeLabel()
        entrance(col)

        ads = AdsManager(this, bannerHolder).also { it.start() }
        updates = Updates(this).also { it.check() }
        updates = UpdateManager(this, root).also { it.start() }
    }

    override fun onPause() {
        ads?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        ads?.destroy()
        updates?.destroy()
        updates?.destroy()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        if (waitingOverlay) {
            waitingOverlay = false
            if (Settings.canDrawOverlays(this)) requestCapture()
            else toast("لم يُمنح إذن الظهور فوق التطبيقات بعد")
        }
        refreshRunning()
        ads?.resume()
        updates?.resume()
        updates?.resume()
    }

    // ===== التشغيل والأذونات =====

    private fun onStartClicked() {
        if (MagnifierService.running) {
            startService(Intent(this, MagnifierService::class.java).setAction(MagnifierService.ACTION_STOP))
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
            toast("فعّل «الظهور فوق التطبيقات» للمكبّرة، ثم ارجع")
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
            toast("تعذّر فتح نافذة إذن تصوير الشاشة")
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
            toast(if (prefs.mode == Mode.TOUCH) "المكبّرة تعمل: اسحب المقبض الذهبي لتظهر" else "المكبّرة تعمل: اسحبها إلى ما تريد")
            moveTaskToBack(true)
        } else {
            toast("لم يُسمح بتصوير الشاشة، فلا تستطيع المكبّرة رؤية ما تحتها")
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
        startBtn.text = if (on) "أوقف المكبّرة" else "شغّل المكبّرة"
        startBtn.danger = on
        statusLine.text = if (on) "المكبّرة تعمل الآن، وتجد أدواتها في الزر العائم" else ""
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
            p < 34 -> "صغيرة"
            p < 67 -> "متوسطة"
            else -> "كبيرة"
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
            textDirection = View.TEXT_DIRECTION_RTL
        }

    private fun heading(s: String): TextView = text(s, Ui.bold(this), 18f, Ui.TEXT, Gravity.START or Gravity.CENTER_VERTICAL)

    private fun valueText(): TextView = text("", Ui.bold(this), 18f, Ui.GOLD, Gravity.END or Gravity.CENTER_VERTICAL)

    private fun row(a: View, b: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.CENTER_VERTICAL
        addView(a, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun topLp(dp: Float) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(dp) }

    private fun slider(max: Int, value: Int, onChange: (Int) -> Unit): SeekBar = SeekBar(this).apply {
        this.max = max
        progress = value.coerceIn(0, max)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        progressTintList = ColorStateList.valueOf(Ui.GOLD)
        progressBackgroundTintList = ColorStateList.valueOf(Ui.withAlpha(Ui.GOLD, 70))
        thumbTintList = ColorStateList.valueOf(Ui.GOLD)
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
    }
}
