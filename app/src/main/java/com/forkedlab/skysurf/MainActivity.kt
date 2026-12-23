package com.forkedlab.skysurf

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import org.json.JSONObject

@SuppressLint("SetTextI18n")
class MainActivity : Activity() {
    private lateinit var config: Config
    private lateinit var page: LinearLayout
    private val dp get() = resources.displayMetrics.density

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        // The key field is on this screen, so keep it out of screenshots and recordings.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        window.isNavigationBarContrastEnforced = false
        config = Config(this)
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(28), px(20), px(140)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(BG); fitsSystemWindows = true; isVerticalScrollBarEnabled = false; addView(page) })
    }

    override fun onResume() { super.onResume(); build() }
    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) { AgentService.me?.wakeChanged(); build() }

    private fun build() {
        page.removeAllViews()
        hero()

        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val service = AgentService.me != null
        head("Setup")
        if (mic) row("Microphone", "Ready", LIME)
        else row("Microphone", "Allow", AMBER) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) }
        toggle("Show the trigger dot: tap to talk and stop", "The dot sits at the bottom of the screen between the navigation buttons. When it is off, start Skysurf with the side button, the quick settings button or the wake word.", config.dot) { config.dot = it; AgentService.me?.dotChanged() }
        toggle("Wake word: say \"ok pixel\"", "Say \"ok pixel\" to talk without touching the phone. The microphone stays on while the screen is on.", config.wake) { config.wake = it; AgentService.me?.wakeChanged() }
        if (service) row("Screen control", "Ready", LIME)
        else row("Screen control", "Turn on", AMBER) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        val inbox = Inbox.me != null
        if (inbox) row("Read notifications", "Ready", LIME)
        else row("Read notifications", "Turn on", AMBER) { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        add(label("For \"who is it from\", \"read the message\" and \"reply\". The phone reads messages out by itself.", 14f, GREY))
        row("Gemini API key", if (config.hasKey) "Saved" else "Missing", if (config.hasKey) LIME else AMBER)
        val key = field(if (config.hasKey) "Type a new key to replace it" else "Your key", true)
        add(key)
        add(button("Save key") { if (key.text.isNotBlank()) { config.apiKey = key.text.toString(); build() } })
        add(label("Free key from Google AI Studio. Requests go to your API project, not your Gemini subscription.", 14f, GREY))
        add(label("Requests today: ${config.usageToday}", 14f, GREY))

        head("Try a command")
        val cmd = field("Open Chrome and find a pizza dough recipe", false)
        add(cmd)
        add(button("Run") {
            val s = AgentService.me
            if (s == null) Toast.makeText(this, "Turn on screen control first", Toast.LENGTH_SHORT).show()
            else if (cmd.text.isNotBlank()) { val t = cmd.text.toString(); moveTaskToBack(true); page.postDelayed({ s.typed(t) }, 500) }
        })

        head("From the lock screen")
        add(label("Phone settings, Advanced features, Side button, Double press, Open app: choose \"Talk to Skysurf\". Two presses then wake the phone, skip the swipe and start listening. There is also a Skysurf button for the quick settings.", 14f, GREY))
        toggle("Listen while the screen is off, for \"unlock the phone\" (uses more battery)", null, config.always) { config.always = it }

        head("Memory")
        val memory = AgentService.me?.memory
        if (memory == null || memory.all.isEmpty()) add(label("Nothing yet. Say \"remember this\" after something worked, or \"remember: my bank is the blue app\".", 14f, GREY))
        else { add(label("Tap a note to read or delete it.", 14f, GREY)); memory.all.reversed().forEach { n -> row(if (n.taught) n.steps else n.words, if (n.taught) "told" else "learned", CYAN) {
            android.app.AlertDialog.Builder(this).setMessage(if (n.taught) n.steps else n.words + "\n\n" + n.steps.replace(" ;; ", "\n")).setPositiveButton("Delete") { _, _ -> memory.drop(n); build() }.setNegativeButton("Keep", null).show() } } }

        head("Games")
        add(label("Teach it left, right, up, down and stop in your voice, then say \"game mode\". The sound stays on this phone.", 14f, GREY))
        add(button("Learn my voice") { val s = AgentService.me; if (s != null) { moveTaskToBack(true); page.postDelayed(s::teach, 500) } })

        head("How it works")
        add(caption("Model"), 12)
        add(spinner(Config.MODELS, Config.MODELS.indexOf(config.model).coerceAtLeast(0)) { config.model = Config.MODELS[it] })
        toggle("Free-tier mode: fewer requests, shorter tasks", null, config.frugal) { config.frugal = it }
        toggle("Read-only mode: no typing, Enter or risky buttons", null, config.readOnly) { config.readOnly = it }
        toggle("Talk back", null, config.speak) { config.speak = it }
        add(caption("Voice"), 12)
        add(spinner(VOICES, Config.VOICES.indexOf(config.voice).coerceAtLeast(0)) {
            if (config.voice != Config.VOICES[it]) { config.voice = Config.VOICES[it]; AgentService.me?.voiceChanged() }
        })
        add(label("Voice: tiny-voca-de is a small German voice that runs on the phone. The voice files come with the app. If the voice cannot start on a phone, Skysurf uses the Android voice.", 14f, GREY))
        toggle("Show the stopwatch", null, config.showClock) { config.showClock = it }
        toggle("Old way: one screenshot, one action", null, config.oldWay) { config.oldWay = it }

        head("Last runs")
        val runs = Stopwatch(this).last(5).lines().mapNotNull { l ->
            runCatching { JSONObject(l) }.getOrNull()?.run { "${optString("words")}\nfirst action ${optLong("firstAction", -1)} ms, done ${optLong("done")} ms, ${optString("result")}" }
        }
        add(LinearLayout(this).apply {
            background = box(CARD, EDGE); setPadding(px(16), px(14), px(16), px(14))
            addView(label(runs.joinToString("\n\n").ifEmpty { "Nothing yet" }, 14f, GREY))
        })
    }

    private fun hero() {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, px(4))
        }
        row.addView(ImageView(this).apply { setImageResource(R.drawable.ic_app) }, LinearLayout.LayoutParams(px(56), px(56)))
        row.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(px(14), 0, 0, 0)
            addView(label("Skysurf", 30f, Color.WHITE, true))
            addView(label("Talk to your phone and it does the tapping.", 15f, GREY))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(row)
    }

    private fun px(v: Int) = (v * dp).toInt()
    private fun add(v: View, top: Int = 8) = page.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(top) })
    private fun head(t: String) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(View(this).apply { background = box(Overlay.CYAN) }, LinearLayout.LayoutParams(px(4), px(14)).apply { marginEnd = px(8) })
        row.addView(label(t.uppercase(), 13f, Overlay.CYAN, true).apply { letterSpacing = 0.1f })
        page.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(28) })
    }
    private fun label(t: String, size: Float, c: Int, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(c); if (bold) typeface = Typeface.DEFAULT_BOLD
        setLineSpacing(0f, 1.15f)
    }
    private fun caption(t: String) = label(t, 13f, GREY, true)
    private fun box(c: Int, edge: Int? = null) = GradientDrawable().apply {
        cornerRadius = 16 * dp; setColor(c); if (edge != null) setStroke(px(1), edge)
    }
    private fun pill(t: String, tone: Int) = TextView(this).apply {
        text = t; textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(tone)
        setPadding(px(10), px(5), px(10), px(5))
        background = box((tone and 0x00FFFFFF) or 0x26000000, (tone and 0x00FFFFFF) or 0x55000000)
    }
    private fun field(hintText: String, secret: Boolean) = EditText(this).apply {
        hint = hintText; setHintTextColor(DIM); setTextColor(Color.WHITE); textSize = 16f
        background = box(CARD, EDGE); setPadding(px(16), px(15), px(16), px(15))
        inputType = InputType.TYPE_CLASS_TEXT or if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        if (secret) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }
    private fun button(t: String, go: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 16f; typeface = Typeface.DEFAULT_BOLD
        setTextColor(BG); minHeight = px(50); setPadding(px(16), 0, px(16), 0)
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), box(Overlay.CYAN), null)
        stateListAnimator = null; setOnClickListener { go() }
    }
    private fun row(t: String, state: String, tone: Int, go: (() -> Unit)? = null) {
        add(LinearLayout(this).apply {
            background = box(CARD, EDGE); setPadding(px(16), px(13), px(16), px(13)); gravity = Gravity.CENTER_VERTICAL
            addView(label(t, 16f, Color.WHITE), LinearLayout.LayoutParams(0, -2, 1f))
            addView(pill(state, tone), LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(10) })
            if (go != null) setOnClickListener { go() }
        })
    }
    private fun spinner(items: List<String>, selected: Int, pick: (Int) -> Unit) = LinearLayout(this).apply {
        background = box(CARD, EDGE); setPadding(px(8), px(4), px(8), px(4))
        addView(Spinner(this@MainActivity).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_item, items).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            setSelection(selected)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) { pick(i) }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }, LinearLayout.LayoutParams(-1, px(46)))
    }
    private fun toggle(t: String, hint: String?, v: Boolean, set: (Boolean) -> Unit) = add(LinearLayout(this).apply {
        background = box(CARD, EDGE); setPadding(px(16), px(12), px(12), px(12)); gravity = Gravity.CENTER_VERTICAL
        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(t, 16f, Color.WHITE))
            if (!hint.isNullOrEmpty()) addView(label(hint, 14f, GREY).apply { setPadding(0, px(4), 0, 0) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(Switch(this@MainActivity).apply {
            isChecked = v
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Overlay.CYAN, GREY))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(0x8022D3EE.toInt(), 0xFF334155.toInt()))
            setOnCheckedChangeListener { _, c -> set(c) }
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(12) })
    })

    private companion object {
        const val BG = 0xFF0B0F14.toInt(); const val CARD = 0xFF141C26.toInt(); const val EDGE = 0xFF243244.toInt()
        const val GREY = 0xFF94A3B8.toInt(); const val DIM = 0xFF64748B.toInt()
        const val LIME = Overlay.LIME; const val CYAN = Overlay.CYAN; const val AMBER = 0xFFFACC15.toInt()
        val VOICES = listOf("Voice: Android system (German)", "Voice: tiny-voca-de female (offline)", "Voice: tiny-voca-de male (offline)")
    }
}
