package com.neonleaf.keyboard

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.util.Locale

/** WebView that never asks for a soft keyboard of its own. */
class KbWebView(ctx: Context) : WebView(ctx) {
    override fun onCheckIsTextEditor(): Boolean = false
    override fun onCreateInputConnection(outAttrs: EditorInfo?): InputConnection? = null
}

/**
 * The real Android keyboard. The keyboard face is the Neon Leaf web keyboard running in a WebView.
 * The web page keeps a hidden text mirror; every change of that mirror is sent here and applied
 * to the real text field.
 */
class NeonLeafIME : InputMethodService() {
    private var web: KbWebView? = null
    private val main = Handler(Looper.getMainLooper())
    private var density = 1f
    private var padPx = 0
    private var sheetOpen = false
    private var regionOn = false
    private val regionRect = android.graphics.Rect()
    private var pageReady = false

    // absolute position of the mirror start inside the editor, and what we believe the selection is
    private var base = 0
    private var bS = 0
    private var bE = 0
    // last selection reported by the editor
    private var evS = 0
    private var evE = 0
    private var checkPosted = false

    private var rec: SpeechRecognizer? = null
    private var ttsEngine: TextToSpeech? = null
    private var ttsReady = false
    private var lastOwnClip = ""
    private var clipListener: ClipboardManager.OnPrimaryClipChangedListener? = null

    override fun onCreate() {
        super.onCreate()
        density = resources.displayMetrics.density
        padPx = (28 * density).toInt()
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val l = ClipboardManager.OnPrimaryClipChangedListener {
                try {
                    val d = cm.primaryClip
                    if (d != null && d.itemCount > 0 && d.description.hasMimeType("text/*") && !isPrivateField()) {
                        val t = d.getItemAt(0).coerceToText(this@NeonLeafIME)?.toString() ?: ""
                        if (t.isNotBlank() && t != lastOwnClip) {
                            js("window.nlClipChanged&&nlClipChanged(" + JSONObject.quote(t) + ")")
                        }
                    }
                } catch (e: Exception) { }
            }
            cm.addPrimaryClipChangedListener(l)
            clipListener = l
        } catch (e: Exception) { }
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        val w = KbWebView(this)
        web = w
        w.setBackgroundColor(Color.TRANSPARENT)
        try { window?.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)) } catch (e: Exception) { }
        w.overScrollMode = View.OVER_SCROLL_NEVER
        w.isVerticalScrollBarEnabled = false
        w.isHorizontalScrollBarEnabled = false
        w.isLongClickable = false
        w.setOnLongClickListener { true }
        w.isHapticFeedbackEnabled = false
        val s = w.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.allowFileAccess = true
        @Suppress("DEPRECATION")
        s.allowUniversalAccessFromFileURLs = true
        @Suppress("DEPRECATION")
        s.allowFileAccessFromFileURLs = true
        s.mediaPlaybackRequiresUserGesture = false
        s.textZoom = 100
        s.setSupportZoom(false)
        w.addJavascriptInterface(Bridge(), "Android")
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                pageReady = true
                pushContext()
            }
        }
        w.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (330 * density).toInt() + padPx
        )
        w.loadUrl("file:///android_asset/web/index.html")
        return w
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        super.onComputeInsets(outInsets)
        val w = web ?: return
        if (w.height <= 0) return
        val loc = IntArray(2)
        w.getLocationInWindow(loc)
        val pad = if (sheetOpen) 0 else padPx
        val top = loc[1] + pad
        if (regionOn) {
            // floating keyboard: the app keeps its full size, only the keyboard takes touches
            val bottom = loc[1] + w.height
            outInsets.contentTopInsets = bottom
            outInsets.visibleTopInsets = bottom
            outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
            outInsets.touchableRegion.set(regionRect.left, loc[1] + regionRect.top, regionRect.right, loc[1] + regionRect.bottom)
            return
        }
        outInsets.contentTopInsets = top
        outInsets.visibleTopInsets = top
        outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(0, top, w.width, loc[1] + w.height)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (info != null) {
            evS = maxOf(info.initialSelStart, 0)
            evE = maxOf(info.initialSelEnd, 0)
        }
        pushContext()
        js("window.nlEnter&&nlEnter(" + JSONObject.quote(enterKind()) + ")")
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        evS = minOf(newSelStart, newSelEnd)
        evE = maxOf(newSelStart, newSelEnd)
        if (!checkPosted) {
            checkPosted = true
            main.postDelayed({
                checkPosted = false
                // the editor moved somewhere we did not put it: reload the text around the cursor
                if (evS != bS || evE != bE) pushContext()
            }, 180)
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        destroyRecognizer()
    }

    override fun onDestroy() {
        try {
            val l = clipListener
            if (l != null) (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).removePrimaryClipChangedListener(l)
        } catch (e: Exception) { }
        destroyRecognizer()
        try { ttsEngine?.shutdown() } catch (e: Exception) { }
        super.onDestroy()
    }

    private fun isPrivateField(): Boolean {
        val t = currentInputEditorInfo?.inputType ?: return false
        val cls = t and InputType.TYPE_MASK_CLASS
        val v = t and InputType.TYPE_MASK_VARIATION
        return when (cls) {
            InputType.TYPE_CLASS_TEXT ->
                v == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> v == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    private fun js(code: String) {
        web?.evaluateJavascript(code, null)
    }

    /** Copy the text around the cursor into the web page's mirror. */
    private fun pushContext() {
        if (!pageReady) return
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(800, 0)?.toString() ?: ""
        val sel = ic.getSelectedText(0)?.toString() ?: ""
        val after = ic.getTextAfterCursor(800, 0)?.toString() ?: ""
        base = evS - before.length
        bS = evS
        bE = evS + sel.length
        js(
            "window.hostCtx&&hostCtx(" + JSONObject.quote(before) + "," + JSONObject.quote(sel) +
                "," + JSONObject.quote(after) + "," + isPrivateField() + ")"
        )
    }

    /** which icon the Enter key shows: follows the field's action like Gboard */
    private fun enterKind(): String {
        val ei = currentInputEditorInfo ?: return "enter"
        if (!enterIsAction()) return "enter"
        return when (ei.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEARCH -> "search"
            EditorInfo.IME_ACTION_SEND -> "send"
            EditorInfo.IME_ACTION_GO -> "go"
            EditorInfo.IME_ACTION_NEXT -> "next"
            EditorInfo.IME_ACTION_DONE -> "done"
            EditorInfo.IME_ACTION_PREVIOUS -> "next"
            else -> "enter"
        }
    }

    private fun applyEdit(o: JSONObject) {
        val ic = currentInputConnection ?: return
        val edit = o.getInt("edit") == 1
        val a = o.getInt("a")
        val b = o.getInt("b")
        var ins = o.getString("ins")
        // Enter arrived together with other text (autocorrect / suggestion / phonetic flush in the same tick):
        // commit the text without the newline, then run the field's action
        var enterTail = false
        if (o.getInt("edit") == 1 && ins.length > 1 && ins.endsWith("\n") && enterIsAction()) {
            ins = ins.substring(0, ins.length - 1)
            enterTail = true
        }
        val ps = o.getInt("ps")
        val pe = o.getInt("pe")
        val ss = o.getInt("ss")
        val se = o.getInt("se")
        var specialEnter = false
        var deferEnter = false
        ic.beginBatchEdit()
        if (edit) {
            if (enterTail) deferEnter = true
            if (ins == "\n" && a == b) {
                // Enter key: do the field's action (search, send, go ...) or a real new line
                if (a != ps || b != pe) ic.setSelection(base + a, base + b)
                if (enterIsAction()) deferEnter = true else ic.commitText("\n", 1)
            } else if (ins.isEmpty() && a == b) {
                if (a != ps || b != pe) ic.setSelection(base + a, base + b)
            } else if (ins.isEmpty() && ps == pe && ps == b && b > a) {
                ic.deleteSurroundingText(b - a, 0)
            } else if (ps == pe && ps == b && b > a) {
                ic.deleteSurroundingText(b - a, 0)
                ic.commitText(ins, 1)
            } else {
                if (!(a == ps && b == pe)) ic.setSelection(base + a, base + b)
                ic.commitText(ins, 1)
            }
            val expect = a + ins.length
            if (!deferEnter && !(ss == expect && se == expect)) ic.setSelection(base + ss, base + se)
        } else {
            ic.setSelection(base + ss, base + se)
        }
        ic.endBatchEdit()
        if (deferEnter) specialEnter = runEnterAction(ic)
        bS = base + minOf(ss, se)
        bE = base + maxOf(ss, se)
        if (specialEnter) main.postDelayed({ pushContext() }, 120)
    }

    /** true when Enter should run the field's action (search, send, go ...) instead of a new line */
    private fun enterIsAction(): Boolean {
        val ei = currentInputEditorInfo ?: return true
        val multi = (ei.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val noAction = (ei.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        return !(multi || noAction)
    }

    /** runs the field's action; falls back to a real Enter key when the app does not handle it */
    private fun runEnterAction(ic: InputConnection): Boolean {
        val ei = currentInputEditorInfo
        val action = if (ei != null) ei.imeOptions and EditorInfo.IME_MASK_ACTION else EditorInfo.IME_ACTION_NONE
        var done = false
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            done = ic.performEditorAction(action)
        }
        if (!done) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        return true
    }

    // ---------------- voice typing ----------------
    private fun fire(type: String, data: String) {
        js("window.__nlSR&&__nlSR(" + JSONObject.quote(type) + "," + JSONObject.quote(data) + ")")
    }

    private fun destroyRecognizer() {
        val r = rec
        rec = null
        if (r != null) {
            try { r.cancel() } catch (e: Exception) { }
            try { r.destroy() } catch (e: Exception) { }
        }
    }

    private fun startRecognizer(lang: String) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fire("error", "not-allowed")
            fire("end", "")
            val i = Intent(this, MicPermissionActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            fire("error", "service-not-allowed")
            fire("end", "")
            return
        }
        destroyRecognizer()
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { if (rec === r) fire("start", "") }
            override fun onBeginningOfSpeech() { if (rec === r) fire("speechstart", "") }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partialResults: Bundle?) {
                if (rec !== r) return
                val l = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!l.isNullOrEmpty()) fire("partial", l[0])
            }
            override fun onResults(results: Bundle?) {
                if (rec !== r) return
                val l = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!l.isNullOrEmpty()) fire("final", l[0])
                fire("end", "")
            }
            override fun onError(error: Int) {
                if (rec !== r) return
                val name = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no-speech"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "not-allowed"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "network"
                    SpeechRecognizer.ERROR_CLIENT -> "aborted"
                    else -> "audio-capture"
                }
                fire("error", name)
                fire("end", "")
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        r.startListening(i)
    }

    // ---------------- speaker (translator) ----------------
    private fun speak(text: String, lang: String) {
        val speakNow: () -> Unit = {
            val t = ttsEngine
            if (t != null) {
                val loc = Locale.forLanguageTag(lang)
                t.setLanguage(loc)
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { main.post { js("window.nlTtsEnd&&nlTtsEnd()") } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { main.post { js("window.nlTtsEnd&&nlTtsEnd()") } }
                })
                t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nl")
            }
        }
        if (ttsEngine == null) {
            ttsEngine = TextToSpeech(this) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) main.post { speakNow() } else js("window.nlTtsEnd&&nlTtsEnd()")
            }
        } else if (ttsReady) {
            speakNow()
        }
    }

    inner class Bridge {
        @JavascriptInterface fun region(l: Int, t: Int, r: Int, b: Int) {
            main.post {
                if (r > l && b > t) {
                    regionRect.set((l * density).toInt(), (t * density).toInt(), (r * density).toInt(), (b * density).toInt())
                    regionOn = true
                } else regionOn = false
            }
        }

        @JavascriptInterface fun layout(h: Int, pad: Int, sheet: Boolean) {
            main.post {
                val w = web ?: return@post
                padPx = (pad * density).toInt()
                sheetOpen = sheet
                val px = minOf((h * density).toInt(), resources.displayMetrics.heightPixels)
                val lp = w.layoutParams
                if (lp != null && lp.height != px) {
                    lp.height = px
                    w.layoutParams = lp
                }
            }
        }
        @JavascriptInterface fun ready() { main.post { pageReady = true; pushContext() } }
        @JavascriptInterface fun hide() { main.post { requestHideSelf(0) } }
        @JavascriptInterface fun edit(json: String) {
            main.post {
                try { applyEdit(JSONObject(json)) } catch (e: Exception) { }
            }
        }
        @JavascriptInterface fun srStart(lang: String) { main.post { startRecognizer(lang) } }
        @JavascriptInterface fun srStop() { main.post { try { rec?.stopListening() } catch (e: Exception) { } } }
        @JavascriptInterface fun srCancel() { main.post { destroyRecognizer() } }
        @JavascriptInterface fun getClip(): String {
            return try {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.primaryClip?.getItemAt(0)?.coerceToText(this@NeonLeafIME)?.toString() ?: ""
            } catch (e: Exception) { "" }
        }
        @JavascriptInterface fun setClip(t: String) {
            main.post {
                try {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    lastOwnClip = t
                    cm.setPrimaryClip(ClipData.newPlainText("Neon Leaf", t))
                } catch (e: Exception) { }
            }
        }
        @JavascriptInterface fun tts(text: String, lang: String) { main.post { speak(text, lang) } }
        @JavascriptInterface fun ttsStop() { main.post { try { ttsEngine?.stop() } catch (e: Exception) { } } }
    }
}
