package com.fitzy.apexcleaner.voice

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.InputMethod
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.UiModeManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.fitzy.apexcleaner.core.AppSettings
import com.fitzy.apexcleaner.core.DiagLog

/**
 * Voice typing (owner request 2026-12-29). Phone: swipe in from the upper right edge for a floating mic, tap it to stop.
 * TV: press the talk button on the remote, press it again to stop. Words go into the selected box, otherwise to the
 * clipboard. Nothing is stored or logged, and password boxes are never typed into.
 */
class VoiceTypingService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val wm by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private val tv by lazy { (getSystemService(UI_MODE_SERVICE) as UiModeManager).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION }
    private var strip: View? = null
    private var panel: LinearLayout? = null
    private var label: TextView? = null
    private var pulse: ObjectAnimator? = null
    private var recognizer: SpeechRecognizer? = null
    private val heard = StringBuilder()
    private var partial = ""
    private var listening = false
    private var stopping = false
    private var offline = true
    private var quietRounds = 0
    private var downKey = 0

    private val finish = Runnable { deliver() }
    private val limit = Runnable { stop() }
    private val hide = Runnable { removePanel() }
    private val watch = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == AppSettings.VOICE_KEY_ON) refresh() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onServiceConnected() {
        serviceInfo = serviceInfo.apply {
            if (tv) flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        }
        AppSettings.prefs(this).registerOnSharedPreferenceChangeListener(watch)
        refresh()
    }

    @android.annotation.TargetApi(33)
    override fun onCreateInputMethod(): InputMethod = InputMethod(this)
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() { cancel() }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refresh()   // folding or rotating changes the screen size
    }

    override fun onDestroy() {
        AppSettings.prefs(this).unregisterOnSharedPreferenceChangeListener(watch)
        cancel()
        strip?.let { runCatching { wm.removeView(it) } }
        strip = null
        super.onDestroy()
    }

    private fun refresh() {
        strip?.let { runCatching { wm.removeView(it) } }
        strip = null
        if (!AppSettings.voiceTyping(this)) { cancel(); return }
        if (!tv) addStrip()
    }

    private fun params(w: Int, h: Int, gravity: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT,
    ).apply { this.gravity = gravity }

    /** A thin unseen strip on the upper right edge that watches for the swipe. */
    @SuppressLint("ClickableViewAccessibility")
    private fun addStrip() {
        // Android lets an app take at most 200dp of an edge away from the back gesture.
        val height = dp(200)
        val view = View(this)
        var downX = 0f
        var downY = 0f
        var used = false
        view.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; used = false }
                MotionEvent.ACTION_MOVE -> if (!used && VoiceRules.isInwardSwipe(e.rawX - downX, e.rawY - downY, dp(24).toFloat())) { used = true; start() }
            }
            true
        }
        if (Build.VERSION.SDK_INT >= 29) view.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            v.systemGestureExclusionRects = listOf(Rect(0, 0, v.width, v.height))
        }
        val lp = params(dp(20), height, Gravity.TOP or Gravity.END).apply { y = (resources.displayMetrics.heightPixels * 0.14f).toInt() }
        runCatching { wm.addView(view, lp); strip = view }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (!tv) return false
        val id = VoiceRules.keyId(event.keyCode, event.scanCode)
        if (event.action == KeyEvent.ACTION_UP) {
            if (id != downKey) return false
            downKey = 0
            return true
        }
        if (id == downKey) return true   // held down: repeats do nothing
        if (System.currentTimeMillis() < AppSettings.voiceLearnUntil(this)) {
            if (!VoiceRules.canAssign(id)) return false
            AppSettings.setVoiceButton(this, id)
            AppSettings.setVoiceLearnUntil(this, 0)
            downKey = id
            show("Talk button saved", pulsing = false)
            main.postDelayed(hide, 2500)
            return true
        }
        if (!AppSettings.voiceTyping(this) || !VoiceRules.isTalkKey(id, AppSettings.voiceButton(this))) return false
        downKey = id
        if (listening) stop() else start()
        return true
    }

    private fun start() {
        if (listening) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return fail("Open Apex and allow the microphone")
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return fail("No speech service on this device")
        heard.clear(); partial = ""; stopping = false; offline = true; quietRounds = 0
        listening = true
        show("Listening. ${if (tv) "Press the button" else "Tap"} to finish", pulsing = true)
        main.postDelayed(limit, 120_000)
        listen()
    }

    /** One round of listening. Android ends a round at each pause, so rounds repeat until the user stops. */
    private fun listen() {
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(listener)
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-AU")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offline),
            )
        }
    }

    private val listener = object : RecognitionListener {
        override fun onResults(results: Bundle?) {
            add(best(results) ?: partial)
            if (stopping) deliver() else listen()
        }

        override fun onPartialResults(results: Bundle?) {
            partial = best(results) ?: partial
            if (partial.isNotEmpty()) label?.text = partial.takeLast(80)
        }

        override fun onError(error: Int) {
            DiagLog.log(this@VoiceTypingService, "voice", "recogniser error $error, offline=$offline")
            add(partial)
            val quiet = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            when {
                stopping -> deliver()
                quiet && ++quietRounds < 4 -> listen()
                quiet -> deliver()
                // No offline English (Australia) on this device: try once more with the online service.
                offline -> { offline = false; listen() }
                heard.isNotEmpty() -> deliver()
                else -> fail(if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) "Android blocked the microphone" else "Voice service error $error")
            }
        }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() { quietRounds = 0 }
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    private fun add(text: String) {
        partial = ""
        if (text.isBlank()) return
        if (heard.isNotEmpty()) heard.append(' ')
        heard.append(text.trim())
    }

    private fun stop() {
        if (!listening || stopping) return
        stopping = true
        pulse?.cancel()
        label?.text = "Typing..."
        recognizer?.stopListening()
        main.postDelayed(finish, 3000)   // in case the service never answers
    }

    private fun deliver() {
        if (!listening) return
        add(partial)
        val text = VoiceRules.punctuate(heard.toString())
        end()
        if (text.isEmpty()) return fail("Didn't hear anything")
        show(type(text), pulsing = false)
        main.postDelayed(hide, 2500)
    }

    /** Types [text] into the selected box, or copies it. Returns what to tell the user. */
    private fun type(text: String): String {
        val node = runCatching { findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
        if (node?.isPassword != true) {
            if (Build.VERSION.SDK_INT >= 33 && commit(text)) return "Typed"
            if (node != null && node.isEditable && setText(node, text)) return "Typed"
        }
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Voice typing", text))
        return "Copied. Paste it where you want it"
    }

    /** Android 13+: type at the cursor the same way a keyboard does. */
    @android.annotation.TargetApi(33)
    private fun commit(text: String): Boolean {
        val im = inputMethod ?: return false
        val info = im.currentInputEditorInfo ?: return false
        val connection = im.currentInputConnection ?: return false
        if (!im.currentInputStarted || info.inputType == InputType.TYPE_NULL || isPassword(info.inputType)) return false
        val around = connection.getSurroundingText(1, 0, 0)
        val before = around?.let { it.text.subSequence(0, it.selectionStart.coerceIn(0, it.text.length)) }
        connection.commitText(VoiceRules.spaced(before, text), 1, null)
        return true
    }

    private fun isPassword(type: Int): Boolean {
        val v = type and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION)
        return v == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            v == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            v == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            v == InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    }

    /** Older Android (and most TVs): rewrite the box with the words added at the cursor. */
    private fun setText(node: AccessibilityNodeInfo, text: String): Boolean {
        val current = if (Build.VERSION.SDK_INT >= 26 && node.isShowingHintText) "" else node.text?.toString().orEmpty()
        val (value, cursor) = VoiceRules.insert(current, node.textSelectionStart, node.textSelectionEnd, text)
        val set = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, set)) return false
        val select = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, select)
        return true
    }

    /** The floating round mic button with a line of text under it. */
    private fun show(message: String, pulsing: Boolean) {
        removePanel()
        val size = dp(if (tv) 88 else 72)
        val button = MicButton(this).apply {
            contentDescription = "Stop voice typing"
            setOnClickListener { if (listening) stop() else removePanel() }
            setOnLongClickListener { cancel(); true }
        }
        val text = TextView(this).apply {
            this.text = message
            setTextColor(0xFFE8ECF4.toInt())
            textSize = if (tv) 18f else 14f
            maxWidth = dp(if (tv) 420 else 240)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply { setColor(0xEE121722.toInt()); cornerRadius = dp(16).toFloat() }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            addView(button, LinearLayout.LayoutParams(size, size).apply { bottomMargin = dp(16); topMargin = dp(8) })
            addView(text)
        }
        val lp = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, if (tv) Gravity.BOTTOM or Gravity.END else Gravity.TOP or Gravity.END)
        lp.x = dp(if (tv) 48 else 16)
        lp.y = if (tv) dp(48) else (resources.displayMetrics.heightPixels * 0.14f).toInt()
        runCatching { wm.addView(box, lp); panel = box; label = text }
        if (pulsing) pulse = ObjectAnimator.ofPropertyValuesHolder(
            button, PropertyValuesHolder.ofFloat(View.SCALE_X, 0.88f, 1f), PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.88f, 1f),
        ).apply { duration = 600; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; start() }
    }

    private fun fail(message: String) {
        end()
        show(message, pulsing = false)
        main.postDelayed(hide, 4000)
    }

    private fun end() {
        listening = false; stopping = false
        main.removeCallbacks(finish); main.removeCallbacks(limit)
        recognizer?.destroy(); recognizer = null
    }

    private fun removePanel() {
        main.removeCallbacks(hide)
        pulse?.cancel(); pulse = null
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null; label = null
    }

    private fun cancel() { end(); heard.clear(); partial = ""; removePanel() }

    /** Bright blue circle with a white microphone, drawn here so it needs no image files. */
    private class MicButton(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            val c = width / 2f
            paint.style = Paint.Style.FILL
            paint.color = 0x5500E5FF
            canvas.drawCircle(c, c, c, paint)
            paint.color = 0xFF00C2FF.toInt()
            canvas.drawCircle(c, c, c * 0.82f, paint)
            paint.color = -1
            canvas.drawRoundRect(c - c * 0.14f, c - c * 0.42f, c + c * 0.14f, c + c * 0.1f, c * 0.14f, c * 0.14f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = c * 0.08f
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawArc(c - c * 0.28f, c - c * 0.32f, c + c * 0.28f, c + c * 0.26f, 0f, 180f, false, paint)
            canvas.drawLine(c, c + c * 0.26f, c, c + c * 0.42f, paint)
        }
    }

    companion object {
        fun isEnabled(ctx: Context): Boolean {
            val me = ComponentName(ctx, VoiceTypingService::class.java)
            val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            return list.split(':').any { it.equals(me.flattenToString(), true) || it.equals(me.flattenToShortString(), true) }
        }
    }
}
