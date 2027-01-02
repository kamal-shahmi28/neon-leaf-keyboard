package com.neonleaf.keyboard

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Setup screen (voice-guided, same design as the web onboarding) and, once the keyboard is
 * ready, a small home screen with a test field.
 */
class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private var web: WebView? = null
    private var player: MediaPlayer? = null
    private var playingStep = 0
    private var pendingStep = 0
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this)
        root.setBackgroundColor(Color.parseColor("#04120A"))
        setContentView(root)
        if (keyboardEnabled() && keyboardSelected()) showHome() else showSetup()
    }

    private fun keyboardEnabled(): Boolean {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        return imm.enabledInputMethodList.any { it.packageName == packageName }
    }

    private fun keyboardSelected(): Boolean {
        val cur = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        return cur != null && cur.startsWith("$packageName/")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun showSetup() {
        root.removeAllViews()
        val w = WebView(this)
        web = w
        w.setBackgroundColor(Color.parseColor("#04120A"))
        w.overScrollMode = View.OVER_SCROLL_NEVER
        val s = w.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.allowFileAccess = true
        s.mediaPlaybackRequiresUserGesture = false
        s.textZoom = 100
        w.addJavascriptInterface(SetupBridge(), "Android")
        root.addView(w, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        w.loadUrl("file:///android_asset/web/setup.html")
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun pill(color: String, radius: Int = 26): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(Color.parseColor(color))
        g.cornerRadius = dp(radius).toFloat()
        return g
    }

    private fun mainButton(text: String, filled: Boolean, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.textSize = 16f
        b.setTextColor(if (filled) Color.parseColor("#04120A") else Color.parseColor("#BFF7CB"))
        val bg = pill(if (filled) "#43FF62" else "#0D2A16", 28)
        if (!filled) bg.setStroke(dp(1), Color.parseColor("#2E8A47"))
        b.background = bg
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54))
        lp.topMargin = dp(12)
        b.layoutParams = lp
        b.setOnClickListener { onClick() }
        return b
    }

    private fun rowButton(icon: String, label: String, sub: String, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(14), dp(12), dp(14), dp(12))
        val bg = pill("#0C2814", 20)
        bg.setStroke(dp(1), Color.parseColor("#1F6B38"))
        row.background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(Color.parseColor("#3343FF62")), bg, null)
        val ic = TextView(this)
        ic.text = icon
        ic.textSize = 20f
        ic.gravity = Gravity.CENTER
        val icbg = GradientDrawable()
        icbg.shape = GradientDrawable.OVAL
        icbg.setColor(Color.parseColor("#14401F"))
        ic.background = icbg
        row.addView(ic, LinearLayout.LayoutParams(dp(44), dp(44)))
        val tx = LinearLayout(this)
        tx.orientation = LinearLayout.VERTICAL
        val t1 = TextView(this)
        t1.text = label
        t1.textSize = 16f
        t1.setTextColor(Color.parseColor("#E6FFEA"))
        val t2 = TextView(this)
        t2.text = sub
        t2.textSize = 12.5f
        t2.setTextColor(Color.parseColor("#7FB58C"))
        tx.addView(t1)
        tx.addView(t2)
        val tlp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        tlp.leftMargin = dp(12)
        row.addView(tx, tlp)
        val ch = TextView(this)
        ch.text = "›"
        ch.textSize = 28f
        ch.setTextColor(Color.parseColor("#43FF62"))
        row.addView(ch)
        val rlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        rlp.topMargin = dp(10)
        row.layoutParams = rlp
        row.isClickable = true
        row.setOnClickListener { onClick() }
        return row
    }

    private fun showHome() {
        stopAudio()
        web?.let { root.removeView(it); it.destroy() }
        web = null
        root.removeAllViews()
        val rbg = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#02140A"), Color.parseColor("#073016"), Color.parseColor("#02100A")))
        root.background = rbg
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(dp(22), dp(44), dp(22), dp(28))

        val logo = android.widget.ImageView(this)
        logo.setImageResource(R.mipmap.ic_launcher)
        logo.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        val lbg = GradientDrawable()
        lbg.cornerRadius = dp(26).toFloat()
        lbg.setColor(Color.parseColor("#0A2A14"))
        lbg.setStroke(dp(2), Color.parseColor("#43FF62"))
        logo.background = lbg
        logo.clipToOutline = true
        logo.elevation = dp(10).toFloat()
        col.addView(logo, LinearLayout.LayoutParams(dp(92), dp(92)))

        val title = TextView(this)
        title.text = "নিয়ন লিফ কিবোর্ড"
        title.textSize = 27f
        title.setTextColor(Color.parseColor("#43FF62"))
        title.gravity = Gravity.CENTER
        title.setPadding(0, dp(16), 0, dp(4))
        col.addView(title)

        val sub = TextView(this)
        sub.text = "বাংলা · English · العربية"
        sub.textSize = 13.5f
        sub.setTextColor(Color.parseColor("#7FB58C"))
        sub.gravity = Gravity.CENTER
        col.addView(sub)

        val ready = keyboardEnabled() && keyboardSelected()
        val chip = LinearLayout(this)
        chip.orientation = LinearLayout.HORIZONTAL
        chip.gravity = Gravity.CENTER_VERTICAL
        chip.setPadding(dp(14), dp(8), dp(16), dp(8))
        val cbg = pill(if (ready) "#0F3A1E" else "#3A2E0A", 30)
        cbg.setStroke(dp(1), Color.parseColor(if (ready) "#2E8A47" else "#B98A1C"))
        chip.background = cbg
        val dot = View(this)
        val dbg = GradientDrawable()
        dbg.shape = GradientDrawable.OVAL
        dbg.setColor(Color.parseColor(if (ready) "#43FF62" else "#FFC53D"))
        dot.background = dbg
        chip.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)))
        val status = TextView(this)
        status.textSize = 14f
        status.setPadding(dp(8), 0, 0, 0)
        status.text = if (ready) "কিবোর্ড প্রস্তুত" else "কিবোর্ড এখনো চালু বা নির্বাচিত নয়"
        status.setTextColor(Color.parseColor(if (ready) "#BFF7CB" else "#FFE6A3"))
        chip.addView(status)
        val clp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        clp.topMargin = dp(18)
        clp.bottomMargin = dp(22)
        col.addView(chip, clp)

        val lab = TextView(this)
        lab.text = "টাইপ করে দেখুন"
        lab.textSize = 13f
        lab.setTextColor(Color.parseColor("#7FB58C"))
        lab.setPadding(dp(4), 0, 0, dp(6))
        col.addView(lab, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val field = EditText(this)
        field.hint = "এখানে লিখুন… / Type here…"
        field.setHintTextColor(Color.parseColor("#7A8F7F"))
        field.setTextColor(Color.parseColor("#1B1B1B"))
        field.textSize = 20f
        field.minLines = 4
        field.gravity = Gravity.TOP or Gravity.START
        field.setPadding(dp(16), dp(14), dp(16), dp(14))
        val fbg = pill("#F8F0D6", 20)
        fbg.setStroke(dp(2), Color.parseColor("#FFD84A"))
        field.background = fbg
        field.elevation = dp(4).toFloat()
        col.addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val primary = mainButton("কিবোর্ড বদলান", true) {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }
        val pg = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.parseColor("#43FF62"), Color.parseColor("#17D17C")))
        pg.cornerRadius = dp(28).toFloat()
        primary.background = pg
        primary.elevation = dp(6).toFloat()
        (primary.layoutParams as LinearLayout.LayoutParams).topMargin = dp(20)
        col.addView(primary)

        col.addView(rowButton("⚙", "কিবোর্ড সেটিংস", "ফোনের কিবোর্ড তালিকা খুলুন") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        col.addView(rowButton("🎙", "মাইক্রোফোনের অনুমতি", "কথা বলে লেখার জন্য") {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
            } else {
                status.text = "মাইক্রোফোনের অনুমতি দেওয়া আছে"
            }
        })
        col.addView(rowButton("🔊", "সেটআপ গাইড আবার শুনুন", "ধাপে ধাপে অডিও নির্দেশনা") { showSetup() })

        val foot = TextView(this)
        foot.text = "Neon Leaf Keyboard · সংস্করণ ১.০"
        foot.textSize = 12f
        foot.setTextColor(Color.parseColor("#4E7A59"))
        foot.gravity = Gravity.CENTER
        foot.setPadding(0, dp(26), 0, 0)
        col.addView(foot)

        val sv = ScrollView(this)
        sv.isFillViewport = true
        sv.addView(col)
        root.addView(sv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
        }
    }

    private fun refreshSetup() {
        web?.evaluateJavascript("window.nlRefresh&&nlRefresh()", null)
    }

    override fun onResume() {
        super.onResume()
        if (web != null) main.postDelayed({ refreshSetup() }, 400)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && web != null) main.postDelayed({ refreshSetup() }, 400)
    }

    // ---- audio: plays each step to the end, never cuts a step that is playing ----
    private fun startStep(n: Int) {
        releasePlayer()
        val res = when (n) {
            1 -> R.raw.step1
            2 -> R.raw.step2
            else -> R.raw.step3
        }
        val p = MediaPlayer.create(this, res) ?: return
        player = p
        playingStep = n
        p.setOnCompletionListener {
            val done = playingStep
            releasePlayer()
            web?.evaluateJavascript("window.nlAudioEnd&&nlAudioEnd($done)", null)
            if (pendingStep > 0) {
                val q = pendingStep
                pendingStep = 0
                startStep(q)
            }
        }
        p.start()
    }

    private fun isPlayingNow(): Boolean {
        return try { player?.isPlaying == true } catch (e: IllegalStateException) { false }
    }

    private fun releasePlayer() {
        try { player?.release() } catch (e: Exception) { }
        player = null
        playingStep = 0
    }

    private fun stopAudio() {
        pendingStep = 0
        releasePlayer()
    }

    override fun onDestroy() {
        stopAudio()
        web?.destroy()
        super.onDestroy()
    }

    inner class SetupBridge {
        @JavascriptInterface fun isEnabled(): Boolean = keyboardEnabled()
        @JavascriptInterface fun isSelected(): Boolean = keyboardSelected()
        @JavascriptInterface fun openSettings() {
            runOnUiThread { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        }
        @JavascriptInterface fun showPicker() {
            runOnUiThread {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
            }
        }
        @JavascriptInterface fun playStep(n: Int) {
            runOnUiThread {
                if (isPlayingNow()) {
                    if (playingStep != n) pendingStep = n
                } else {
                    startStep(n)
                }
            }
        }
        @JavascriptInterface fun stopAudio() { runOnUiThread { this@MainActivity.stopAudio() } }
        @JavascriptInterface fun done() { runOnUiThread { showHome() } }
    }
}
